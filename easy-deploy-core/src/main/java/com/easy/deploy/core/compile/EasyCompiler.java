package com.easy.deploy.core.compile;

import com.easy.deploy.core.i18n.Messages;

import com.easy.deploy.core.global.event.bean.EasyResult;
import com.easy.deploy.core.global.event.constant.EasyEventConstant;
import com.easy.deploy.core.global.event.notice.EasyNoticeEvent;
import com.easy.deploy.core.global.event.notice.EasyNoticeListener;
import com.easy.deploy.core.reader.beans.CommitLogFile;
import com.easy.deploy.core.reader.beans.idea.EasyIdeaConfig;
import com.easy.deploy.core.reader.beans.idea.EasyModuleConfig;
import com.easy.deploy.core.reader.beans.idea.ModuleFileLocation;
import com.easy.deploy.core.reader.manager.MultiRepoManager;
import com.easy.deploy.core.reader.manager.idea.EasyIdeaProjectConfigManager;
import com.easy.deploy.core.reader.maven.MavenClasspathResolver;
import com.easy.deploy.core.reader.maven.MavenProjectReader;
import com.easy.deploy.util.SpringContextUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * 增量编译单个 .java 文件（Windows / macOS / Linux）
 *
 * classpath 组成：
 * 1. 文件所属模块的输出目录；
 * 2. Maven 模块：mvn 解析出的依赖（同级模块解析为它们的 target/classes，外部依赖为本地仓库 jar）；
 * 3. IDEA 模块：.iml 中依赖的模块输出目录、模块库和项目库；
 * 4. 项目中的 lib、libs、WEB-INF/lib 目录下的 jar（非 Maven 的老项目常见）。
 *
 * javac 参数写入临时参数文件（@argfile），避免 Windows 命令行长度限制，也不依赖 cmd 或 shell。
 */
public class EasyCompiler {

    private static final Logger log = LoggerFactory.getLogger(EasyCompiler.class);
    private static final List<EasyNoticeListener> resultListeners = new ArrayList<>();
    private static final long COMPILE_TIMEOUT_SECONDS = 300;

    /**
     * 单线程执行：多个文件依次编译，避免同时触发多次 mvn 依赖解析
     */
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "easy-compiler");
        thread.setDaemon(true);
        return thread;
    });

    public static void compile(CommitLogFile source) {
        EXECUTOR.submit(() -> {
            try {
                doCompile(source);
            } catch (Exception e) {
                logToUI(Messages.get("core.compile.error", e.getMessage()));
                log.error(Messages.log("core.compile.log.error"), e);
                fireResult(source, false);
            }
        });
    }

    private static void doCompile(CommitLogFile source) {
        MultiRepoManager multiRepoManager = SpringContextUtil.getBean(MultiRepoManager.class);
        EasyIdeaProjectConfigManager configManager = SpringContextUtil.getBean(EasyIdeaProjectConfigManager.class);
        String localRepoRoot = multiRepoManager.getCurrentRepo().getRepositoryConfig().getLocalRepoRoot();
        EasyIdeaConfig ideaConfig = configManager.getEasyIdeaConfig();
        String localRelPath = source.getLocalRelPath();
        String localAbsPath = source.getLocalAbsPath();
        if (!new File(localAbsPath).exists()) {
            logToUI(Messages.get("core.compile.fileMissing", localRelPath));
            log.warn(Messages.log("core.compile.log.fileMissing"), localAbsPath);
            fireResult(source, false);
            return;
        }
        if (!"java".equalsIgnoreCase(source.getExtension())) {
            logToUI(Messages.get("core.compile.notJava", localRelPath));
            return;
        }

        ModuleFileLocation location = configManager.locate(localAbsPath);
        if (location == null || location.getKind() != ModuleFileLocation.Kind.SOURCE) {
            logToUI(Messages.get("core.compile.notInModule", localRelPath));
            log.warn(Messages.log("core.compile.log.notInModule"), localAbsPath);
            fireResult(source, false);
            return;
        }
        EasyModuleConfig module = location.getModule();
        List<EasyModuleConfig> modules = ideaConfig.getModuleConfigList();
        String languageLevel = module.getLanguageLevel() != null ? module.getLanguageLevel() : ideaConfig.getLanguageLevel();
        String jdkHome = configManager.getJdkPath(module.getJdkName());
        if (jdkHome == null) {
            jdkHome = ideaConfig.getJdkPath();
        }
        String javac = JdkLocator.findJavac(jdkHome, languageLevel);
        if (javac == null) {
            logToUI(Messages.get("core.compile.noJavac"));
            fireResult(source, false);
            return;
        }

        logToUI(Messages.get("core.compile.start", localRelPath, module.getModuleName()));
        log.info(Messages.log("core.compile.log.start"), localAbsPath, module.getModuleName(), javac, languageLevel);

        List<String> classpath = buildClasspath(module, modules, localRepoRoot, EasyCompiler::logToUI);
        if (classpath == null) {
            fireResult(source, false);
            return;
        }

        File outputDir = new File(module.getClassOutPutDir());
        if (!outputDir.isDirectory() && !outputDir.mkdirs()) {
            logToUI(Messages.get("core.compile.outputDirFailed", outputDir));
            fireResult(source, false);
            return;
        }

        List<String> args = new ArrayList<>();
        args.add("-encoding");
        args.add(module.getEncoding() != null ? module.getEncoding() : "UTF-8");
        if (languageLevel != null && !languageLevel.isBlank()) {
            int javacVersion = JdkLocator.jdkVersion(new File(javac).getParentFile().getParentFile());
            if (module.isUseRelease() && javacVersion >= 9) {
                args.add("--release");
                args.add(languageLevel);
            } else {
                args.add("-source");
                args.add(languageLevel);
                args.add("-target");
                args.add(languageLevel);
            }
        }
        args.add("-nowarn");
        args.addAll(module.getCompilerArgs());
        args.add("-d");
        args.add(outputDir.getAbsolutePath());
        args.add("-cp");
        args.add(String.join(File.pathSeparator, classpath));
        // sourcepath 只放本模块的源码目录（含 generated-sources 等）：同模块中引用的类即使还没编译也能找到。
        // 不放被依赖模块的源码：javac 会在源码比 .class 新时改读源码，而解析那些源码需要对方模块自己的依赖，容易失败。
        args.add("-sourcepath");
        args.add(String.join(File.pathSeparator, module.getSourceDirs()));
        // 只编译选中的文件，sourcepath 中被引用的类不重新生成 .class
        args.add("-implicit:none");
        if (!module.getAnnotationProcessorPaths().isEmpty()) {
            args.add("-processorpath");
            List<String> processorPath = new ArrayList<>(module.getAnnotationProcessorPaths());
            processorPath.addAll(classpath);
            args.add(String.join(File.pathSeparator, processorPath));
        }
        args.add(localAbsPath);

        CompileResult result = runJavac(javac, args, new File(module.getModuleDir()));
        if (result.success) {
            logToUI(Messages.get("core.compile.success"));
            if (!result.output.isBlank()) {
                log.debug(Messages.log("core.compile.log.javacOutput"), result.output);
            }
            log.info(Messages.log("core.compile.log.success"), localAbsPath);
            fireResult(source, true);
        } else {
            logToUI(Messages.get("core.compile.failed"));
            logToUI(result.output);
            String hint = dependencyHint(module, modules);
            if (hint != null && looksLikeMissingType(result.output)) {
                logToUI(hint);
            }
            log.error(Messages.log("core.compile.log.failed"), result.output);
            fireResult(source, false);
        }
    }

    /**
     * 组装 classpath；Maven 依赖解析失败时返回 null（错误已输出到界面）
     */
    static List<String> buildClasspath(EasyModuleConfig module, List<EasyModuleConfig> modules, String localRepoRoot,
                                       Consumer<String> output) {
        LinkedHashSet<String> entries = new LinkedHashSet<>();
        entries.add(module.getClassOutPutDir());

        if (module.isMaven()) {
            List<String> mavenClasspath = new MavenClasspathResolver().resolve(module, modules, output);
            if (mavenClasspath == null) {
                output.accept(Messages.get("core.compile.mavenFailed"));
                return null;
            }
            entries.addAll(mavenClasspath);
        }

        // IDEA 模块依赖（递归）和库
        Map<String, EasyModuleConfig> byKey = new HashMap<>();
        for (EasyModuleConfig m : modules) {
            byKey.putIfAbsent(m.getModuleKey(), m);
        }
        Deque<EasyModuleConfig> queue = new ArrayDeque<>();
        Set<String> visited = new HashSet<>();
        queue.add(module);
        while (!queue.isEmpty()) {
            EasyModuleConfig current = queue.poll();
            if (!visited.add(current.getModuleKey())) {
                continue;
            }
            if (current != module && current.getClassOutPutDir() != null) {
                entries.add(current.getClassOutPutDir());
            }
            entries.addAll(current.getLibraryPaths());
            for (String key : current.getDependencyKeys()) {
                EasyModuleConfig dep = byKey.get(key);
                // Maven 模块间的依赖已由 mvn 解析，这里只处理 IDEA 模块依赖
                if (dep != null && !(module.isMaven() && key.contains(":") && !key.startsWith("idea:"))) {
                    queue.add(dep);
                }
            }
        }

        // 非 Maven 项目：lib、libs、WEB-INF/lib 目录
        if (!module.isMaven()) {
            for (String dir : MavenProjectReader.findLibDirs(localRepoRoot, 6)) {
                entries.add(dir + File.separator + "*");
            }
        }
        entries.removeIf(e -> e == null || e.isBlank());
        return expandWildcardEntries(new ArrayList<>(entries));
    }

    /**
     * 展开 classpath 中的目录通配符（lib/*）。通配符展开由 java/javac 的 C 启动器在解析命令行 argv 时完成，
     * 而 javac 从 @argfile 读取参数时不经过启动器，通配符不会被展开，必须显式列出目录下的 jar。
     */
    static List<String> expandWildcardEntries(List<String> entries) {
        List<String> result = new ArrayList<>();
        for (String entry : entries) {
            if (entry.endsWith("*")) {
                File dir = new File(entry.substring(0, entry.length() - 1));
                File[] jars = dir.listFiles((d, name) -> name.endsWith(".jar") || name.endsWith(".zip"));
                if (jars != null) {
                    Arrays.sort(jars, Comparator.comparing(File::getName));
                    for (File jar : jars) {
                        result.add(jar.getAbsolutePath());
                    }
                }
            } else {
                result.add(entry);
            }
        }
        return result;
    }

    /**
     * 依赖的同项目模块中，输出目录为空的模块（还没编译过）
     */
    static String dependencyHint(EasyModuleConfig module, List<EasyModuleConfig> modules) {
        Map<String, EasyModuleConfig> byKey = new HashMap<>();
        for (EasyModuleConfig m : modules) {
            byKey.putIfAbsent(m.getModuleKey(), m);
        }
        List<String> notCompiled = new ArrayList<>();
        for (String key : module.getDependencyKeys()) {
            EasyModuleConfig dep = byKey.get(key);
            if (dep == null || dep.getClassOutPutDir() == null) {
                continue;
            }
            String[] files = new File(dep.getClassOutPutDir()).list();
            if (files == null || files.length == 0) {
                notCompiled.add(dep.getModuleName());
            }
        }
        if (notCompiled.isEmpty()) {
            return Messages.get("core.compile.hint.otherModule");
        }
        return Messages.get("core.compile.hint.notCompiled", String.join(Messages.get("core.compile.listSeparator"), notCompiled));
    }

    private static boolean looksLikeMissingType(String output) {
        return output.contains("不存在") || output.contains("找不到符号") // i18n-ignore: 匹配 javac 输出
                || output.contains("does not exist") || output.contains("cannot find symbol");
    }

    private static CompileResult runJavac(String javac, List<String> args, File workDir) {
        File argFile = null;
        Process process = null;
        try {
            argFile = File.createTempFile("easy-javac-", ".args");
            Files.write(argFile.toPath(), quoteArgs(args), StandardCharsets.UTF_8);
            // 让 javac 用 UTF-8 输出错误信息（JDK 18+ 由 stdout/stderr.encoding 控制，旧版本由 file.encoding 控制）
            ProcessBuilder pb = new ProcessBuilder(javac,
                    "-J-Dfile.encoding=UTF-8", "-J-Dstdout.encoding=UTF-8", "-J-Dstderr.encoding=UTF-8",
                    "@" + argFile.getAbsolutePath());
            if (workDir.isDirectory()) {
                pb.directory(workDir);
            }
            pb.redirectErrorStream(true);
            process = pb.start();
            StringBuilder output = new StringBuilder();
            Charset charset = StandardCharsets.UTF_8;
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), charset))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    output.append(line).append('\n');
                }
            }
            if (!process.waitFor(COMPILE_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                return new CompileResult(false, Messages.get("core.compile.javacTimeout"));
            }
            return new CompileResult(process.exitValue() == 0, output.toString());
        } catch (IOException e) {
            return new CompileResult(false, Messages.get("core.compile.javacFailed", javac, e.getMessage()));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new CompileResult(false, Messages.get("core.compile.interrupted"));
        } finally {
            if (process != null && process.isAlive()) {
                process.destroyForcibly();
            }
            if (argFile != null && !argFile.delete()) {
                argFile.deleteOnExit();
            }
        }
    }

    /**
     * javac 参数文件格式：含空格或特殊字符的参数用双引号包住，反斜杠和双引号需要转义
     */
    static List<String> quoteArgs(List<String> args) {
        List<String> lines = new ArrayList<>();
        for (String arg : args) {
            if (arg.isEmpty() || arg.matches(".*[\\s\"'\\\\#].*")) {
                lines.add("\"" + arg.replace("\\", "\\\\").replace("\"", "\\\"") + "\"");
            } else {
                lines.add(arg);
            }
        }
        return lines;
    }

    private record CompileResult(boolean success, String output) {
    }

    private static void fireResult(CommitLogFile source, boolean success) {
        EasyResult result = new EasyResult(EasyEventConstant.EASY_CODE_COMPILE, success);
        result.setData(source);
        fireCompileResultEvent(result);
    }

    private static void logToUI(String message) {
        EasyResult result = new EasyResult();
        result.setData(message);
        for (EasyNoticeListener listener : resultListeners) {
            listener.onResult(new EasyNoticeEvent(result));
        }
    }

    public static void addResultListener(EasyNoticeListener listener) {
        resultListeners.add(listener);
    }

    public static void removeResultListener(EasyNoticeListener listener) {
        resultListeners.remove(listener);
    }

    private static void fireCompileResultEvent(EasyResult result) {
        for (EasyNoticeListener listener : resultListeners) {
            listener.onResult(new EasyNoticeEvent(result));
        }
    }
}
