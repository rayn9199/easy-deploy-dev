package com.easy.deploy.core.reader.maven;

import com.easy.deploy.core.i18n.Messages;

import com.easy.deploy.core.reader.beans.idea.EasyModuleConfig;
import com.easy.deploy.core.util.OsUtils;
import com.easy.deploy.core.util.XmlUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * 读取 Maven 项目结构（不需要执行 mvn）
 *
 * 支持：
 * - 多模块、多层嵌套聚合（modules 可以指向目录或 pom 文件）；
 * - profiles 中声明的模块（全部纳入，不判断激活条件）；
 * - parent 继承（relativePath 指向的本地父 pom，以及本地仓库中的外部父 pom，例如 spring-boot-starter-parent）；
 * - ${...} 属性替换：project.*、parent 继承的 properties、系统属性、环境变量；
 * - 自定义 sourceDirectory / outputDirectory / resources；
 * - build-helper-maven-plugin add-source / add-resource 增加的目录；
 * - target/generated-sources 下的生成源码目录；
 * - maven-compiler-plugin 的 source / target / release / encoding / annotationProcessorPaths；
 * - war 模块的 webapp 目录（maven-war-plugin warSourceDirectory）。
 *
 * 不支持：根据激活条件选择 profile、扩展插件（extensions）改写的模型。
 */
public class MavenProjectReader {

    private static final Logger log = LoggerFactory.getLogger(MavenProjectReader.class);
    private static final Pattern PROPERTY_PATTERN = Pattern.compile("\\$\\{([^}]+)}");
    private static final int MAX_PARENT_DEPTH = 15;

    /**
     * 已解析的 pom 文件缓存，key 为规范化后的文件路径
     */
    private final Map<String, PomModel> pomCache = new HashMap<>();
    private final File localRepository;

    public MavenProjectReader() {
        this(MavenEnvironment.localRepository());
    }

    public MavenProjectReader(File localRepository) {
        this.localRepository = localRepository;
    }

    /**
     * 判断目录是否是 Maven 项目（根目录有 pom.xml）
     */
    public static boolean isMavenProject(String projectRoot) {
        return projectRoot != null && new File(projectRoot, "pom.xml").isFile();
    }

    /**
     * 读取项目下所有模块（包含根模块；packaging 为 pom 的聚合模块不返回）
     *
     * @param projectRoot 根目录（存在 pom.xml）
     * @return 模块列表，按聚合声明顺序
     */
    public List<EasyModuleConfig> read(String projectRoot) {
        List<EasyModuleConfig> result = new ArrayList<>();
        File rootPom = new File(projectRoot, "pom.xml");
        if (!rootPom.isFile()) {
            return result;
        }
        Set<String> visited = new HashSet<>();
        Deque<File> queue = new ArrayDeque<>();
        queue.add(rootPom);
        List<PomModel> models = new ArrayList<>();
        while (!queue.isEmpty()) {
            File pom = queue.poll();
            String key = canonical(pom);
            if (!visited.add(key)) {
                continue;
            }
            PomModel model = load(pom);
            if (model == null) {
                continue;
            }
            models.add(model);
            for (String module : model.modules) {
                File moduleFile = new File(pom.getParentFile(), module);
                File modulePom = moduleFile.isDirectory() ? new File(moduleFile, "pom.xml") : moduleFile;
                if (modulePom.isFile()) {
                    queue.add(modulePom);
                } else {
                    log.warn(Messages.log("core.maven.log.modulePomMissing"), module, modulePom);
                }
            }
        }
        String rootDir = new File(projectRoot).getAbsoluteFile().toPath().normalize().toString();
        for (PomModel model : models) {
            if ("pom".equals(model.packaging)) {
                continue;
            }
            result.add(toModuleConfig(model, rootDir));
        }
        return result;
    }

    // ------------------------------------------------------------------ 模型构建

    private EasyModuleConfig toModuleConfig(PomModel model, String projectRoot) {
        EasyModuleConfig config = new EasyModuleConfig();
        config.setConfigSource(EasyModuleConfig.SOURCE_MAVEN);
        config.setProjectRoot(projectRoot);
        config.setPomPath(model.pomFile.getAbsolutePath());
        config.setGroupId(model.groupId);
        config.setArtifactId(model.artifactId);
        config.setPackaging(model.packaging);
        config.setModuleName(model.artifactId);
        String baseDir = model.baseDir();
        config.setModuleDir(baseDir);

        // 源码目录
        String sourceDirectory = model.interpolate(model.effective("sourceDirectory"));
        config.addSourceDir(resolvePath(baseDir, sourceDirectory != null ? sourceDirectory : "src/main/java"));
        for (String dir : model.buildHelperDirs("add-source", "sources", "source")) {
            config.addSourceDir(resolvePath(baseDir, dir));
        }
        String buildDirectory = model.interpolate(model.effective("directory"));
        String buildDir = resolvePath(baseDir, buildDirectory != null ? buildDirectory : "target");
        // 生成源码（annotations 由 javac 生成，不是源码目录）
        File generated = new File(buildDir, "generated-sources");
        File[] generatedDirs = generated.listFiles(File::isDirectory);
        if (generatedDirs != null) {
            Arrays.sort(generatedDirs);
            for (File dir : generatedDirs) {
                if (!"annotations".equals(dir.getName())) {
                    config.addSourceDir(dir.getAbsolutePath());
                }
            }
        }

        // 资源目录
        List<String> resources = model.resources();
        if (resources.isEmpty()) {
            resources = List.of("src/main/resources");
        }
        for (String dir : resources) {
            config.addResourceDir(resolvePath(baseDir, model.interpolate(dir)));
        }
        for (String dir : model.buildHelperDirs("add-resource", "resources", "resource")) {
            config.addResourceDir(resolvePath(baseDir, dir));
        }

        // 输出目录
        String outputDirectory = model.interpolate(model.effective("outputDirectory"));
        config.setClassOutPutDir(outputDirectory != null
                ? resolvePath(baseDir, outputDirectory)
                : new File(buildDir, "classes").getAbsolutePath());

        // web 目录
        if ("war".equals(model.packaging)) {
            String warSource = model.pluginConfig("maven-war-plugin", "warSourceDirectory");
            config.setWebappDir(resolvePath(baseDir, warSource != null ? warSource : "src/main/webapp"));
        }

        // 编译参数
        String release = firstNonBlank(model.pluginConfig("maven-compiler-plugin", "release"),
                model.property("maven.compiler.release"));
        String source = firstNonBlank(model.pluginConfig("maven-compiler-plugin", "source"),
                model.property("maven.compiler.source"));
        String target = firstNonBlank(model.pluginConfig("maven-compiler-plugin", "target"),
                model.property("maven.compiler.target"));
        if (release != null) {
            config.setLanguageLevel(normalizeLevel(release));
            config.setUseRelease(true);
        } else if (target != null || source != null) {
            config.setLanguageLevel(normalizeLevel(target != null ? target : source));
        }
        config.setEncoding(firstNonBlank(model.pluginConfig("maven-compiler-plugin", "encoding"),
                model.property("project.build.sourceEncoding")));
        // -parameters：Spring Boot 父 pom 默认开启，Spring 6.1 起按参数名绑定需要它
        String parameters = firstNonBlank(model.pluginConfig("maven-compiler-plugin", "parameters"),
                model.property("maven.compiler.parameters"));
        if ("true".equalsIgnoreCase(parameters)) {
            config.getCompilerArgs().add("-parameters");
        }
        for (String arg : model.compilerArgs()) {
            if (!config.getCompilerArgs().contains(arg)) {
                config.getCompilerArgs().add(arg);
            }
        }

        // 注解处理器（例如 lombok、mapstruct），在本地仓库中查找对应 jar
        for (String[] gav : model.annotationProcessorPaths()) {
            File jar = repositoryJar(gav[0], gav[1], gav[2]);
            if (jar != null && jar.isFile()) {
                config.getAnnotationProcessorPaths().add(jar.getAbsolutePath());
            } else {
                log.debug(Messages.log("core.maven.log.processorMissing"), gav[0], gav[1], gav[2]);
            }
        }

        // 直接依赖（用于模块间编译顺序）
        for (String[] dep : model.dependencies()) {
            config.getDependencyKeys().add(dep[0] + ":" + dep[1]);
        }
        return config;
    }

    // ------------------------------------------------------------------ pom 加载

    PomModel load(File pomFile) {
        String key = canonical(pomFile);
        if (pomCache.containsKey(key)) {
            return pomCache.get(key);
        }
        pomCache.put(key, null); // 防止父子循环
        PomModel model = null;
        try {
            Document document = XmlUtils.parse(pomFile);
            model = new PomModel(pomFile, document.getDocumentElement());
            model.parent = loadParent(model, 0);
            model.resolveCoordinates();
        } catch (Exception e) {
            log.warn(Messages.log("core.maven.log.pomFailed"), pomFile, e);
        }
        pomCache.put(key, model);
        return model;
    }

    private PomModel loadParent(PomModel model, int depth) {
        Element parent = XmlUtils.child(model.project, "parent");
        if (parent == null || depth > MAX_PARENT_DEPTH) {
            return null;
        }
        String groupId = XmlUtils.text(parent, "groupId");
        String artifactId = XmlUtils.text(parent, "artifactId");
        String version = XmlUtils.text(parent, "version");
        String relativePath = XmlUtils.text(parent, "relativePath");
        boolean explicitEmpty = XmlUtils.child(parent, "relativePath") != null && relativePath == null;
        // 1. relativePath（默认 ../pom.xml）指向的本地 pom，坐标一致时才算
        if (!explicitEmpty) {
            File candidate = new File(model.pomFile.getParentFile(), relativePath != null ? relativePath : "../pom.xml");
            if (candidate.isDirectory()) {
                candidate = new File(candidate, "pom.xml");
            }
            if (candidate.isFile()) {
                PomModel local = load(candidate);
                if (local != null && Objects.equals(local.artifactId, artifactId)
                        && (groupId == null || Objects.equals(local.groupId, groupId))) {
                    return local;
                }
            }
        }
        // 2. 本地仓库中的父 pom（例如 spring-boot-starter-parent）
        if (groupId != null && artifactId != null && version != null) {
            File repoPom = repositoryFile(groupId, artifactId, version, "pom");
            if (repoPom != null && repoPom.isFile()) {
                return load(repoPom);
            }
            log.debug(Messages.log("core.maven.log.parentMissing"), groupId, artifactId, version);
        }
        return null;
    }

    private File repositoryJar(String groupId, String artifactId, String version) {
        return repositoryFile(groupId, artifactId, version, "jar");
    }

    private File repositoryFile(String groupId, String artifactId, String version, String extension) {
        if (localRepository == null || groupId == null || artifactId == null || version == null
                || version.contains("${")) {
            return null;
        }
        File dir = new File(localRepository, groupId.replace('.', File.separatorChar)
                + File.separator + artifactId + File.separator + version);
        return new File(dir, artifactId + "-" + version + "." + extension);
    }

    // ------------------------------------------------------------------ 工具方法

    static String resolvePath(String baseDir, String path) {
        if (path == null) {
            return null;
        }
        String normalized = path.replace('\\', '/').replace("/", File.separator);
        File file = new File(normalized);
        if (!file.isAbsolute()) {
            file = new File(baseDir, normalized);
        }
        return file.toPath().normalize().toString();
    }

    /**
     * 1.8 → 8，保留 11、17、21 等
     */
    static String normalizeLevel(String level) {
        if (level == null) {
            return null;
        }
        String trimmed = level.trim();
        if (trimmed.startsWith("1.") && trimmed.length() > 2) {
            return trimmed.substring(2);
        }
        return trimmed;
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank() && !value.contains("${")) {
                return value.trim();
            }
        }
        return null;
    }

    private static String canonical(File file) {
        try {
            return file.getCanonicalPath();
        } catch (IOException e) {
            return file.getAbsolutePath();
        }
    }

    /**
     * 查找项目目录下（不含 target、node_modules、隐藏目录）的 jar 目录，例如 lib、WEB-INF/lib
     */
    public static List<String> findLibDirs(String root, int maxDepth) {
        List<String> result = new ArrayList<>();
        Path rootPath = new File(root).toPath();
        try (Stream<Path> stream = Files.walk(rootPath, maxDepth)) {
            stream.filter(Files::isDirectory)
                    .filter(p -> {
                        String name = p.getFileName() == null ? "" : p.getFileName().toString();
                        return "lib".equals(name) || "libs".equals(name);
                    })
                    .filter(p -> !containsIgnoredSegment(rootPath.relativize(p)))
                    .forEach(p -> result.add(p.toString()));
        } catch (IOException e) {
            log.debug(Messages.log("core.maven.log.libDirFailed"), root, e);
        }
        return result;
    }

    private static boolean containsIgnoredSegment(Path relative) {
        for (Path segment : relative) {
            String name = segment.toString();
            if (name.startsWith(".") || "target".equals(name) || "build".equals(name)
                    || "node_modules".equals(name) || "out".equals(name)) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ pom 模型

    /**
     * 单个 pom 文件的轻量模型，按需沿 parent 链查找继承值
     */
    final class PomModel {
        final File pomFile;
        final Element project;
        PomModel parent;
        String groupId;
        String artifactId;
        String version;
        String packaging;
        final List<String> modules = new ArrayList<>();
        final Map<String, String> properties = new HashMap<>();

        PomModel(File pomFile, Element project) {
            this.pomFile = pomFile.getAbsoluteFile();
            this.project = project;
            Element props = XmlUtils.child(project, "properties");
            for (Element prop : XmlUtils.children(props)) {
                properties.put(prop.getTagName(), prop.getTextContent().trim());
            }
            Element modulesElement = XmlUtils.child(project, "modules");
            for (Element module : XmlUtils.children(modulesElement, "module")) {
                String text = module.getTextContent().trim();
                if (!text.isEmpty()) {
                    modules.add(text);
                }
            }
            // profiles 中声明的模块也纳入，避免漏掉按环境聚合的模块
            for (Element profile : XmlUtils.children(XmlUtils.child(project, "profiles"), "profile")) {
                for (Element module : XmlUtils.children(XmlUtils.child(profile, "modules"), "module")) {
                    String text = module.getTextContent().trim();
                    if (!text.isEmpty() && !modules.contains(text)) {
                        modules.add(text);
                    }
                }
            }
        }

        void resolveCoordinates() {
            Element parentElement = XmlUtils.child(project, "parent");
            groupId = XmlUtils.text(project, "groupId");
            if (groupId == null && parentElement != null) {
                groupId = XmlUtils.text(parentElement, "groupId");
            }
            artifactId = XmlUtils.text(project, "artifactId");
            version = XmlUtils.text(project, "version");
            if (version == null && parentElement != null) {
                version = XmlUtils.text(parentElement, "version");
            }
            String declaredPackaging = XmlUtils.text(project, "packaging");
            packaging = declaredPackaging == null ? "jar" : declaredPackaging;
            groupId = interpolate(groupId);
            version = interpolate(version);
            packaging = interpolate(packaging);
        }

        String baseDir() {
            return pomFile.getParentFile().toPath().normalize().toString();
        }

        /**
         * 属性值：本 pom → 父 pom 链
         */
        String rawProperty(String name) {
            for (PomModel model = this; model != null; model = model.parent) {
                String value = model.properties.get(name);
                if (value != null) {
                    return value;
                }
            }
            return null;
        }

        String property(String name) {
            return interpolate(rawProperty(name));
        }

        /**
         * build 下的直接配置项（sourceDirectory、outputDirectory、directory），可继承
         */
        String effective(String buildChild) {
            for (PomModel model = this; model != null; model = model.parent) {
                String value = XmlUtils.text(model.project, "build", buildChild);
                if (value != null) {
                    // 父 pom 中的 ${basedir}/${project.basedir} 指向子模块目录，交给 interpolate 处理
                    return value;
                }
            }
            return null;
        }

        /**
         * 资源目录，子 pom 声明了 resources 时完全覆盖父 pom
         */
        List<String> resources() {
            for (PomModel model = this; model != null; model = model.parent) {
                Element resources = XmlUtils.path(model.project, "build", "resources");
                if (resources != null) {
                    List<String> dirs = new ArrayList<>();
                    for (Element resource : XmlUtils.children(resources, "resource")) {
                        String dir = XmlUtils.text(resource, "directory");
                        if (dir != null) {
                            dirs.add(dir);
                        }
                    }
                    return dirs;
                }
            }
            return Collections.emptyList();
        }

        /**
         * 插件配置项：本 pom 的 plugins → pluginManagement → 父 pom 链
         */
        String pluginConfig(String pluginArtifactId, String configName) {
            for (PomModel model = this; model != null; model = model.parent) {
                for (Element plugin : model.plugins(pluginArtifactId)) {
                    String value = XmlUtils.text(plugin, "configuration", configName);
                    if (value != null) {
                        String interpolated = interpolate(value);
                        if (interpolated != null && !interpolated.contains("${")) {
                            return interpolated;
                        }
                    }
                }
            }
            return null;
        }

        private List<Element> plugins(String pluginArtifactId) {
            List<Element> result = new ArrayList<>();
            Element build = XmlUtils.child(project, "build");
            if (build == null) {
                return result;
            }
            collectPlugins(XmlUtils.child(build, "plugins"), pluginArtifactId, result);
            collectPlugins(XmlUtils.path(build, "pluginManagement", "plugins"), pluginArtifactId, result);
            return result;
        }

        private void collectPlugins(Element plugins, String pluginArtifactId, List<Element> result) {
            for (Element plugin : XmlUtils.children(plugins, "plugin")) {
                if (pluginArtifactId.equals(XmlUtils.text(plugin, "artifactId"))) {
                    result.add(plugin);
                }
            }
        }

        /**
         * build-helper-maven-plugin 在本 pom 中声明的目录（不继承 pluginManagement）
         */
        List<String> buildHelperDirs(String goal, String listName, String itemName) {
            List<String> dirs = new ArrayList<>();
            Element plugins = XmlUtils.path(project, "build", "plugins");
            for (Element plugin : XmlUtils.children(plugins, "plugin")) {
                if (!"build-helper-maven-plugin".equals(XmlUtils.text(plugin, "artifactId"))) {
                    continue;
                }
                for (Element execution : XmlUtils.children(XmlUtils.child(plugin, "executions"), "execution")) {
                    boolean matches = false;
                    for (Element g : XmlUtils.children(XmlUtils.child(execution, "goals"), "goal")) {
                        if (goal.equals(g.getTextContent().trim())) {
                            matches = true;
                        }
                    }
                    if (!matches) {
                        continue;
                    }
                    Element list = XmlUtils.path(execution, "configuration", listName);
                    for (Element item : XmlUtils.children(list, itemName)) {
                        // add-resource 的 resource 下是 directory 子元素，add-source 的 source 直接是文本
                        String value = XmlUtils.child(item, "directory") != null
                                ? XmlUtils.text(item, "directory")
                                : item.getTextContent().trim();
                        String interpolated = interpolate(value);
                        if (interpolated != null && !interpolated.isEmpty() && !interpolated.contains("${")) {
                            dirs.add(interpolated);
                        }
                    }
                }
            }
            return dirs;
        }

        /**
         * 本 pom 声明的依赖 [groupId, artifactId]（不含 test 范围）
         */
        List<String[]> dependencies() {
            List<String[]> result = new ArrayList<>();
            for (Element dep : XmlUtils.children(XmlUtils.child(project, "dependencies"), "dependency")) {
                String scope = XmlUtils.text(dep, "scope");
                if ("test".equals(scope)) {
                    continue;
                }
                String g = interpolate(XmlUtils.text(dep, "groupId"));
                String a = interpolate(XmlUtils.text(dep, "artifactId"));
                if (g != null && a != null) {
                    result.add(new String[]{g, a});
                }
            }
            return result;
        }

        /**
         * maven-compiler-plugin compilerArgs 中的参数（取最近一层声明的）
         * 只保留 -X/-A/-W/-parameters 这类不依赖文件路径的参数
         */
        List<String> compilerArgs() {
            List<String> result = new ArrayList<>();
            for (PomModel model = this; model != null; model = model.parent) {
                for (Element plugin : model.plugins("maven-compiler-plugin")) {
                    Element args = XmlUtils.path(plugin, "configuration", "compilerArgs");
                    for (Element arg : XmlUtils.children(args, "arg")) {
                        String value = interpolate(arg.getTextContent().trim());
                        if (value.startsWith("-A") || value.startsWith("-X") || value.startsWith("-W")
                                || "-parameters".equals(value)) {
                            result.add(value);
                        }
                    }
                }
                if (!result.isEmpty()) {
                    return result;
                }
            }
            return result;
        }

        /**
         * maven-compiler-plugin annotationProcessorPaths 中的 [groupId, artifactId, version]
         */
        List<String[]> annotationProcessorPaths() {
            List<String[]> result = new ArrayList<>();
            for (PomModel model = this; model != null; model = model.parent) {
                for (Element plugin : model.plugins("maven-compiler-plugin")) {
                    Element paths = XmlUtils.path(plugin, "configuration", "annotationProcessorPaths");
                    for (Element path : XmlUtils.children(paths)) {
                        String g = interpolate(XmlUtils.text(path, "groupId"));
                        String a = interpolate(XmlUtils.text(path, "artifactId"));
                        String v = interpolate(XmlUtils.text(path, "version"));
                        if (v == null) {
                            v = managedVersion(g, a);
                        }
                        if (g != null && a != null && v != null) {
                            result.add(new String[]{g, a, v});
                        }
                    }
                }
                if (!result.isEmpty()) {
                    return result;
                }
            }
            return result;
        }

        /**
         * dependencyManagement 中声明的版本（不展开 import 的 BOM）
         */
        private String managedVersion(String g, String a) {
            for (PomModel model = this; model != null; model = model.parent) {
                Element deps = XmlUtils.path(model.project, "dependencyManagement", "dependencies");
                for (Element dep : XmlUtils.children(deps, "dependency")) {
                    if (Objects.equals(g, model.interpolate(XmlUtils.text(dep, "groupId")))
                            && Objects.equals(a, model.interpolate(XmlUtils.text(dep, "artifactId")))) {
                        String v = interpolate(XmlUtils.text(dep, "version"));
                        if (v != null && !v.contains("${")) {
                            return v;
                        }
                    }
                }
            }
            return null;
        }

        /**
         * 替换 ${...}，未知属性保持原样
         */
        String interpolate(String value) {
            if (value == null) {
                return null;
            }
            String current = value;
            for (int round = 0; round < 10 && current.contains("${"); round++) {
                Matcher matcher = PROPERTY_PATTERN.matcher(current);
                StringBuilder sb = new StringBuilder();
                boolean changed = false;
                while (matcher.find()) {
                    String name = matcher.group(1);
                    String replacement = lookup(name);
                    if (replacement != null) {
                        changed = true;
                        matcher.appendReplacement(sb, Matcher.quoteReplacement(replacement));
                    } else {
                        matcher.appendReplacement(sb, Matcher.quoteReplacement(matcher.group(0)));
                    }
                }
                matcher.appendTail(sb);
                current = sb.toString();
                if (!changed) {
                    break;
                }
            }
            return current;
        }

        private String lookup(String name) {
            switch (name) {
                case "basedir":
                case "project.basedir":
                    return baseDir();
                case "project.groupId":
                case "pom.groupId":
                    return groupId;
                case "project.artifactId":
                case "pom.artifactId":
                    return artifactId;
                case "project.version":
                case "pom.version":
                    return version;
                case "project.parent.groupId":
                    return parent != null ? parent.groupId : null;
                case "project.parent.version":
                    return parent != null ? parent.version : null;
                case "project.build.directory": {
                    String dir = effective("directory");
                    if (dir == null || dir.contains("${project.build.directory}")) {
                        return new File(baseDir(), "target").getAbsolutePath();
                    }
                    return resolvePath(baseDir(), interpolate(dir));
                }
                case "project.build.sourceDirectory": {
                    String dir = effective("sourceDirectory");
                    return resolvePath(baseDir(), dir != null ? interpolate(dir) : "src/main/java");
                }
                case "project.build.outputDirectory": {
                    String dir = effective("outputDirectory");
                    if (dir == null) {
                        return new File(lookup("project.build.directory"), "classes").getAbsolutePath();
                    }
                    return resolvePath(baseDir(), interpolate(dir));
                }
                case "user.home":
                    return OsUtils.userHome();
                default:
                    break;
            }
            String prop = rawProperty(name);
            if (prop != null) {
                return prop;
            }
            if (name.startsWith("env.")) {
                return System.getenv(name.substring(4));
            }
            return System.getProperty(name);
        }
    }
}
