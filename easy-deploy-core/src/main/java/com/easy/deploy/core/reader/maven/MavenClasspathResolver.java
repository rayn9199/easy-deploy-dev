package com.easy.deploy.core.reader.maven;

import com.easy.deploy.core.i18n.Messages;

import com.easy.deploy.core.reader.beans.idea.EasyModuleConfig;
import com.easy.deploy.core.util.AppPaths;
import com.easy.deploy.core.util.OsUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * 解析 Maven 模块的编译 classpath
 *
 * 做法：在项目根目录对整个 reactor 执行一次
 *   mvn -B compile dependency:build-classpath -Dmaven.main.skip=true ...
 * maven.main.skip 让 compile 阶段不真正编译，只是让 reactor 把同级模块解析为它们的 target/classes 目录，
 * 不需要先 install 到本地仓库。每个模块的 classpath 写入缓存目录的一个文件。
 *
 * 结果按项目缓存：所有 pom.xml 的路径和修改时间不变时直接复用，改了 pom 会自动重新解析。
 */
public class MavenClasspathResolver {

    private static final Logger log = LoggerFactory.getLogger(MavenClasspathResolver.class);

    private static final String DEPENDENCY_PLUGIN = "org.apache.maven.plugins:maven-dependency-plugin:3.6.1:build-classpath";
    private static final long TIMEOUT_MINUTES = 10;

    /**
     * 内存缓存：项目签名 → (模块键 → classpath)
     */
    private static final Map<String, Map<String, List<String>>> MEMORY_CACHE = new ConcurrentHashMap<>();

    private final File cacheRoot;

    public MavenClasspathResolver() {
        this(AppPaths.cacheDir());
    }

    public MavenClasspathResolver(File cacheRoot) {
        this.cacheRoot = cacheRoot;
    }

    /**
     * 获取模块的 classpath（依赖 jar + 同级模块输出目录）
     *
     * @param module   模块（必须是 Maven 模块）
     * @param modules  同一项目的所有模块（用于计算缓存签名）
     * @param output   mvn 输出的消费器，可为 null
     * @return classpath 条目；解析失败返回 null
     */
    public synchronized List<String> resolve(EasyModuleConfig module, List<EasyModuleConfig> modules, Consumer<String> output) {
        String projectRoot = module.getProjectRoot();
        String signature = signature(projectRoot, modules);
        Map<String, List<String>> cached = MEMORY_CACHE.get(signature);
        if (cached == null) {
            File cacheDir = new File(cacheRoot, "maven-cp" + File.separator + signature);
            cached = readCacheDir(cacheDir);
            if (cached == null) {
                cached = runMaven(projectRoot, cacheDir, output);
            }
            if (cached != null) {
                MEMORY_CACHE.put(signature, cached);
            }
        }
        if (cached == null) {
            return null;
        }
        return cached.get(fileKey(module.getGroupId(), module.getArtifactId()));
    }

    /**
     * 清除内存缓存（磁盘缓存以签名区分，pom 变化后自然失效）
     */
    public static void clearCache() {
        MEMORY_CACHE.clear();
    }

    private Map<String, List<String>> runMaven(String projectRoot, File cacheDir, Consumer<String> output) {
        File tmpDir = new File(cacheDir.getParentFile(), cacheDir.getName() + ".tmp");
        deleteDir(tmpDir);
        if (!tmpDir.mkdirs()) {
            log.warn(Messages.log("core.maven.log.cacheDirFailed"), tmpDir);
            return null;
        }
        String mvn = MavenEnvironment.findMvn(projectRoot);
        // ${project.groupId} 由 Maven 在每个模块里替换，用来区分各模块的输出文件
        String outputFile = new File(tmpDir, "${project.groupId}__${project.artifactId}.cp").getAbsolutePath();
        List<String> args = new ArrayList<>(Arrays.asList(
                "-B", "-q",
                "compile",
                DEPENDENCY_PLUGIN,
                "-Dmaven.main.skip=true",
                "-Dmaven.test.skip=true",
                "-Dmaven.resources.skip=true",
                "-Dmdep.includeScope=compile",
                "-Dmdep.outputFile=" + outputFile
        ));
        List<String> command = buildCommand(mvn, args);
        emit(output, Messages.get("core.maven.resolving"));
        log.info(Messages.log("core.maven.log.resolve"), projectRoot, command);
        Process process = null;
        try {
            ProcessBuilder pb = new ProcessBuilder(command);
            pb.directory(new File(projectRoot));
            pb.redirectErrorStream(true);
            String javaHome = System.getenv("JAVA_HOME");
            if (javaHome == null || javaHome.isBlank()) {
                // Maven 需要 JAVA_HOME；没有设置时使用运行本程序的 JDK
                pb.environment().put("JAVA_HOME", System.getProperty("java.home"));
            }
            process = pb.start();
            StringBuilder mvnOutput = new StringBuilder();
            Charset charset = OsUtils.isWindows() ? Charset.forName("GBK") : StandardCharsets.UTF_8;
            Process p = process;
            Thread reader = new Thread(() -> {
                try (BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream(), charset))) {
                    String line;
                    while ((line = br.readLine()) != null) {
                        mvnOutput.append(line).append('\n');
                    }
                } catch (IOException ignored) {
                    // 进程结束
                }
            }, "maven-classpath-output");
            reader.setDaemon(true);
            reader.start();
            if (!process.waitFor(TIMEOUT_MINUTES, TimeUnit.MINUTES)) {
                process.destroyForcibly();
                emit(output, Messages.get("core.compile.mavenTimeout", TIMEOUT_MINUTES));
                return null;
            }
            reader.join(2000);
            if (process.exitValue() != 0) {
                emit(output, Messages.get("core.maven.failed", mvn, process.exitValue()));
                emit(output, tail(mvnOutput.toString(), 30));
                log.warn(Messages.log("core.maven.log.failed"), process.exitValue(), mvnOutput);
                deleteDir(tmpDir);
                return null;
            }
            Map<String, List<String>> result = readFiles(tmpDir);
            deleteDir(cacheDir);
            if (!tmpDir.renameTo(cacheDir)) {
                log.debug(Messages.log("core.maven.log.renameFailed"), tmpDir, cacheDir);
            }
            emit(output, Messages.get("core.maven.done", result.size()));
            return result;
        } catch (IOException e) {
            emit(output, Messages.get("core.maven.cannotRun", mvn, e.getMessage(), MavenEnvironment.MVN_PROPERTY));
            log.warn(Messages.log("core.maven.log.runFailed"), e);
            deleteDir(tmpDir);
            return null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } finally {
            if (process != null && process.isAlive()) {
                process.destroyForcibly();
            }
        }
    }

    static List<String> buildCommand(String mvn, List<String> args) {
        List<String> command = new ArrayList<>();
        if (OsUtils.isWindows()) {
            // mvn.cmd / mvnw.cmd 是批处理文件，需要通过 cmd 执行
            command.add("cmd");
            command.add("/c");
        } else if ("mvn".equals(mvn)) {
            // 没找到绝对路径时交给登录 shell 查找 PATH
            StringBuilder sb = new StringBuilder("mvn");
            for (String arg : args) {
                sb.append(' ').append(shellQuote(arg));
            }
            return OsUtils.shellCommand(sb.toString());
        }
        command.add(mvn);
        command.addAll(args);
        return command;
    }

    private static String shellQuote(String arg) {
        return "'" + arg.replace("'", "'\\''") + "'";
    }

    private Map<String, List<String>> readCacheDir(File cacheDir) {
        if (!cacheDir.isDirectory()) {
            return null;
        }
        try {
            return readFiles(cacheDir);
        } catch (IOException e) {
            return null;
        }
    }

    private static Map<String, List<String>> readFiles(File dir) throws IOException {
        Map<String, List<String>> result = new HashMap<>();
        File[] files = dir.listFiles((d, name) -> name.endsWith(".cp"));
        if (files == null) {
            return result;
        }
        for (File file : files) {
            String name = file.getName();
            String key = name.substring(0, name.length() - 3);
            String content = Files.readString(file.toPath(), StandardCharsets.UTF_8).trim();
            List<String> entries = new ArrayList<>();
            if (!content.isEmpty()) {
                for (String entry : content.split(File.pathSeparator)) {
                    if (!entry.isBlank()) {
                        entries.add(entry.trim());
                    }
                }
            }
            result.put(key, entries);
        }
        return result;
    }

    static String fileKey(String groupId, String artifactId) {
        return groupId + "__" + artifactId;
    }

    /**
     * 项目签名：项目路径 + 每个 pom 的路径和修改时间
     */
    static String signature(String projectRoot, List<EasyModuleConfig> modules) {
        List<String> parts = new ArrayList<>();
        parts.add(projectRoot);
        Set<String> poms = new TreeSet<>();
        File rootPom = new File(projectRoot, "pom.xml");
        poms.add(rootPom.getAbsolutePath() + "@" + rootPom.lastModified());
        for (EasyModuleConfig module : modules) {
            if (module.getPomPath() != null) {
                File pom = new File(module.getPomPath());
                poms.add(pom.getAbsolutePath() + "@" + pom.lastModified());
            }
        }
        // 聚合 pom（packaging=pom）不在模块列表中，补充每个模块目录向上到项目根目录的 pom
        for (EasyModuleConfig module : modules) {
            File dir = module.getModuleDir() == null ? null : new File(module.getModuleDir()).getParentFile();
            while (dir != null && dir.getAbsolutePath().startsWith(projectRoot)) {
                File pom = new File(dir, "pom.xml");
                if (pom.isFile()) {
                    poms.add(pom.getAbsolutePath() + "@" + pom.lastModified());
                }
                dir = dir.getParentFile();
            }
        }
        parts.addAll(poms);
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(String.join("\n", parts).getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 12; i++) {
                sb.append(String.format("%02x", digest[i]));
            }
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(String.join("\n", parts).hashCode());
        }
    }

    private static void emit(Consumer<String> output, String message) {
        if (output != null && message != null && !message.isEmpty()) {
            output.accept(message);
        }
    }

    private static String tail(String text, int lines) {
        String[] all = text.split("\n");
        int from = Math.max(0, all.length - lines);
        return String.join("\n", Arrays.copyOfRange(all, from, all.length));
    }

    private static void deleteDir(File dir) {
        File[] files = dir.listFiles();
        if (files != null) {
            for (File file : files) {
                if (file.isDirectory()) {
                    deleteDir(file);
                } else if (!file.delete()) {
                    log.debug(Messages.log("core.maven.log.deleteFileFailed"), file);
                }
            }
        }
        if (dir.exists() && !dir.delete()) {
            log.debug(Messages.log("core.maven.log.deleteDirFailed"), dir);
        }
    }
}
