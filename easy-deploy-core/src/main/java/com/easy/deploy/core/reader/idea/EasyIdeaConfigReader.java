package com.easy.deploy.core.reader.idea;

import com.easy.deploy.core.i18n.Messages;

import com.easy.deploy.core.reader.beans.config.MultiRepositoryConfig;
import com.easy.deploy.core.reader.beans.idea.EasyIdeaConfig;
import com.easy.deploy.core.reader.beans.idea.EasyModuleConfig;
import com.easy.deploy.core.reader.constant.IdeaConstant;
import com.easy.deploy.core.reader.manager.MultiRepoManager;
import com.easy.deploy.core.reader.manager.idea.EasyIdeaGlobalConfigManager;
import com.easy.deploy.core.reader.maven.MavenProjectReader;
import com.easy.deploy.core.util.XmlUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import java.io.File;
import java.util.*;

/**
 * 读取当前仓库的模块结构
 *
 * 优先级：
 * 1. Maven：根目录有 pom.xml 时按 pom 解析所有模块（多模块、嵌套模块、自定义目录）；
 * 2. IDEA：.idea/modules.xml 中列出的 .iml 模块，补充 Maven 没有覆盖的模块（例如非 Maven 的普通模块）；
 * 3. 约定：都没有时，把仓库根目录当成一个模块（src 或 src/main/java，输出 out/production/<名称>）。
 *
 * 同一个模块目录只保留一份配置；Maven 模块会合并 IDEA 中的 JDK 和语言级别。
 */
public class EasyIdeaConfigReader {

    private static final Logger log = LoggerFactory.getLogger(EasyIdeaConfigReader.class);

    private final MultiRepoManager multiRepoManager;
    private final EasyIdeaGlobalConfigManager easyIdeaGlobalConfigManager;

    public EasyIdeaConfigReader(MultiRepoManager multiRepoManager, EasyIdeaGlobalConfigManager easyIdeaGlobalConfigManager) {
        this.multiRepoManager = multiRepoManager;
        this.easyIdeaGlobalConfigManager = easyIdeaGlobalConfigManager;
    }

    public EasyIdeaConfig read() {
        if (multiRepoManager == null) {
            return new EasyIdeaConfig();
        }
        MultiRepositoryConfig currentRepo = multiRepoManager.getCurrentRepo();
        if (currentRepo == null || currentRepo.getRepositoryConfig() == null) {
            return new EasyIdeaConfig();
        }
        String localRepoRoot = currentRepo.getRepositoryConfig().getLocalRepoRoot();
        if (localRepoRoot == null) {
            return new EasyIdeaConfig();
        }
        Map<String, String> jdkMap = easyIdeaGlobalConfigManager != null ? easyIdeaGlobalConfigManager.getJdkMap() : null;
        return read(localRepoRoot, jdkMap);
    }

    /**
     * 读取指定目录的模块结构
     *
     * @param localRepoRoot 仓库根目录
     * @param jdkMap        IDEA 中的 JDK 名称 → 路径，可为 null
     */
    public EasyIdeaConfig read(String localRepoRoot, Map<String, String> jdkMap) {
        String root = new File(localRepoRoot).getAbsoluteFile().toPath().normalize().toString();
        EasyIdeaConfig config = new EasyIdeaConfig();

        // 1. Maven 模块
        List<EasyModuleConfig> mavenModules = new ArrayList<>();
        if (MavenProjectReader.isMavenProject(root)) {
            try {
                mavenModules = new MavenProjectReader().read(root);
                log.info(Messages.log("core.idea.log.mavenModules"), mavenModules.size(), root);
            } catch (Exception e) {
                log.error(Messages.log("core.idea.log.mavenFailed"), root, e);
            }
        }

        // 2. IDEA 模块
        List<EasyModuleConfig> ideaModules = new ArrayList<>();
        for (String imlPath : readModuleXMLList(root)) {
            try {
                EasyModuleConfig moduleConfig = readModuleOutputDir(imlPath, root);
                if (moduleConfig != null) {
                    ideaModules.add(moduleConfig);
                }
            } catch (Exception e) {
                log.error(Messages.log("core.idea.log.moduleFailed"), imlPath, e);
            }
        }
        String projectSdk = readProjectSDK(root);
        String projectLanguageLevel = readProjectLanguageLevel(root);
        String projectEncoding = readProjectEncoding(root);

        // 3. 合并：同一模块目录以 Maven 为准，补上 IDEA 的 JDK
        Map<String, EasyModuleConfig> ideaByDir = new HashMap<>();
        for (EasyModuleConfig idea : ideaModules) {
            ideaByDir.putIfAbsent(idea.getModuleDir(), idea);
        }
        List<EasyModuleConfig> modules = new ArrayList<>();
        Set<String> mavenDirs = new HashSet<>();
        for (EasyModuleConfig maven : mavenModules) {
            mavenDirs.add(maven.getModuleDir());
            EasyModuleConfig idea = ideaByDir.get(maven.getModuleDir());
            if (idea != null) {
                maven.setJdkName(idea.getJdkName());
                if (maven.getLanguageLevel() == null) {
                    maven.setLanguageLevel(idea.getLanguageLevel());
                }
            }
            modules.add(maven);
        }
        for (EasyModuleConfig idea : ideaModules) {
            if (mavenDirs.contains(idea.getModuleDir())) {
                continue;
            }
            // IDEA 为 Maven 项目生成的根聚合模块没有源码目录，跳过
            if (idea.getSourceDirs().isEmpty() && idea.getResourceDirs().isEmpty()) {
                continue;
            }
            modules.add(idea);
        }

        // 4. 约定兜底
        if (modules.isEmpty()) {
            EasyModuleConfig fallback = defaultModule(root);
            if (fallback != null) {
                modules.add(fallback);
            }
        }

        // 5. JDK 与语言级别
        for (EasyModuleConfig module : modules) {
            if (module.getJdkName() == null || IdeaConstant.IDEA_INHERITED_JDK.equals(module.getJdkName())) {
                module.setJdkName(projectSdk);
            }
            if (module.getLanguageLevel() == null || module.getLanguageLevel().isEmpty()) {
                module.setLanguageLevel(projectLanguageLevel);
            }
            // 编译编码：Maven 模块沿用 pom 声明，其余用 .idea/encodings.xml 的项目默认编码
            if (module.getEncoding() == null) {
                module.setEncoding(projectEncoding);
            }
            if (module.getProjectRoot() == null) {
                module.setProjectRoot(root);
            }
        }

        config.setModuleConfigList(modules);
        // 兼容单模块：用第一个模块的配置填充顶层字段
        if (!modules.isEmpty()) {
            EasyModuleConfig first = modules.get(0);
            config.setSourceDir(first.getSourceDir());
            config.setClassOutPutDir(first.getClassOutPutDir());
            config.setLanguageLevel(first.getLanguageLevel());
            config.setJdkName(first.getJdkName());
        }
        if (config.getJdkName() == null) {
            config.setJdkName(projectSdk);
        }
        if (jdkMap != null && config.getJdkName() != null) {
            config.setJdkPath(jdkMap.get(config.getJdkName()));
        }
        return config;
    }

    /**
     * 没有 pom.xml 也没有 .iml 时，按目录约定推断单模块
     */
    private EasyModuleConfig defaultModule(String root) {
        File rootDir = new File(root);
        EasyModuleConfig module = new EasyModuleConfig();
        module.setConfigSource(EasyModuleConfig.SOURCE_DEFAULT);
        module.setModuleName(rootDir.getName());
        module.setModuleDir(root);
        module.setProjectRoot(root);
        File mavenLayout = new File(rootDir, "src/main/java");
        if (mavenLayout.isDirectory()) {
            module.addSourceDir(mavenLayout.getAbsolutePath());
            File resources = new File(rootDir, "src/main/resources");
            if (resources.isDirectory()) {
                module.addResourceDir(resources.getAbsolutePath());
            }
        } else {
            module.addSourceDir(new File(rootDir, "src").getAbsolutePath());
        }
        module.setClassOutPutDir(new File(rootDir, "out" + File.separator + "production" + File.separator + rootDir.getName())
                .getAbsolutePath());
        return module;
    }

    /**
     * 从 .idea/modules.xml 中读取所有模块的 .iml 文件路径
     */
    private List<String> readModuleXMLList(String localRepoRoot) {
        List<String> imlFilePathList = new ArrayList<>();
        File modulesXml = new File(localRepoRoot, ".idea" + File.separator + "modules.xml");
        if (!modulesXml.isFile()) {
            return imlFilePathList;
        }
        try {
            Document document = XmlUtils.parse(modulesXml);
            NodeList moduleNodes = document.getElementsByTagName("module");
            for (int k = 0; k < moduleNodes.getLength(); k++) {
                Node moduleNode = moduleNodes.item(k);
                if (moduleNode.getNodeType() != Node.ELEMENT_NODE) {
                    continue;
                }
                String imlFilePath = ((Element) moduleNode).getAttribute("filepath");
                if (imlFilePath.isEmpty()) {
                    continue;
                }
                imlFilePath = toLocalPath(imlFilePath.replace("$PROJECT_DIR$", localRepoRoot), null, localRepoRoot);
                if (new File(imlFilePath).isFile()) {
                    imlFilePathList.add(imlFilePath);
                }
            }
        } catch (Exception e) {
            log.warn(Messages.log("core.idea.log.modulesXmlFailed"), modulesXml, e);
        }
        return imlFilePathList;
    }

    /**
     * 读取项目 SDK 名称（.idea/misc.xml 的 project-jdk-name）
     */
    public String readProjectSDK(String localRepoRoot) {
        Element rootManager = readProjectRootManager(localRepoRoot);
        if (rootManager == null) {
            return null;
        }
        String name = rootManager.getAttribute("project-jdk-name");
        return name.isEmpty() ? null : name;
    }

    /**
     * 读取项目语言级别（.idea/misc.xml 的 languageLevel，例如 JDK_1_8 → 8）
     */
    private String readProjectLanguageLevel(String localRepoRoot) {
        Element rootManager = readProjectRootManager(localRepoRoot);
        if (rootManager == null) {
            return null;
        }
        return normalizeIdeaLevel(rootManager.getAttribute("languageLevel"));
    }

    /**
     * 读取项目默认编码（.idea/encodings.xml 中 <file url="PROJECT" charset="GBK" />，
     * 或新版 IDEA 写入组件的 defaultCharset 属性）
     */
    public String readProjectEncoding(String localRepoRoot) {
        File encodingsXml = new File(localRepoRoot, ".idea" + File.separator + "encodings.xml");
        if (!encodingsXml.isFile()) {
            return null;
        }
        try {
            Document document = XmlUtils.parse(encodingsXml);
            NodeList components = document.getElementsByTagName("component");
            for (int i = 0; i < components.getLength(); i++) {
                Element component = (Element) components.item(i);
                if (!"Encoding".equals(component.getAttribute("name"))) {
                    continue;
                }
                for (Element file : XmlUtils.children(component, "file")) {
                    if ("PROJECT".equals(file.getAttribute("url"))) {
                        String charset = file.getAttribute("charset");
                        if (!charset.isEmpty()) {
                            return charset;
                        }
                    }
                }
                String defaultCharset = component.getAttribute("defaultCharset");
                if (!defaultCharset.isEmpty()) {
                    return defaultCharset;
                }
            }
        } catch (Exception e) {
            log.warn(Messages.log("core.idea.log.encodingsXmlFailed"), encodingsXml, e);
        }
        return null;
    }

    private Element readProjectRootManager(String localRepoRoot) {
        File miscXml = new File(localRepoRoot, ".idea" + File.separator + "misc.xml");
        if (!miscXml.isFile()) {
            return null;
        }
        try {
            Document document = XmlUtils.parse(miscXml);
            NodeList components = document.getElementsByTagName("component");
            for (int i = 0; i < components.getLength(); i++) {
                Element component = (Element) components.item(i);
                if ("ProjectRootManager".equals(component.getAttribute("name"))
                        || !component.getAttribute("project-jdk-name").isEmpty()) {
                    return component;
                }
            }
        } catch (Exception e) {
            log.warn(Messages.log("core.idea.log.miscXmlFailed"), miscXml, e);
        }
        return null;
    }

    /**
     * 读取单个 .iml 模块配置：源码目录、资源目录、输出目录、语言级别、JDK、依赖的模块和库
     */
    private EasyModuleConfig readModuleOutputDir(String imlPath, String localRepoRoot) throws Exception {
        EasyModuleConfig config = new EasyModuleConfig();
        config.setConfigSource(EasyModuleConfig.SOURCE_IDEA);
        config.setProjectRoot(localRepoRoot);
        File imlFile = new File(imlPath);
        String moduleName = imlFile.getName();
        if (moduleName.endsWith(".iml")) {
            moduleName = moduleName.substring(0, moduleName.length() - 4);
        }
        config.setModuleName(moduleName);
        String moduleDir = imlFile.getAbsoluteFile().getParentFile().toPath().normalize().toString();
        config.setJdkName(IdeaConstant.IDEA_INHERITED_JDK);

        Document document = XmlUtils.parse(imlFile);
        Element rootManager = null;
        NodeList components = document.getElementsByTagName("component");
        for (int i = 0; i < components.getLength(); i++) {
            Element component = (Element) components.item(i);
            if ("NewModuleRootManager".equals(component.getAttribute("name"))) {
                rootManager = component;
                break;
            }
        }
        if (rootManager == null) {
            config.setModuleDir(moduleDir);
            return config;
        }
        config.setLanguageLevel(normalizeIdeaLevel(rootManager.getAttribute("LANGUAGE_LEVEL")));

        // content 根目录（.iml 放在 .idea/modules 下时，模块目录以 content url 为准）
        String contentRoot = null;
        for (Element content : XmlUtils.children(rootManager, "content")) {
            String url = toLocalPath(content.getAttribute("url"), moduleDir, localRepoRoot);
            if (contentRoot == null) {
                contentRoot = url;
            }
            for (Element sourceFolder : XmlUtils.children(content, "sourceFolder")) {
                String folder = toLocalPath(sourceFolder.getAttribute("url"), moduleDir, localRepoRoot);
                boolean test = "true".equals(sourceFolder.getAttribute("isTestSource"));
                String type = sourceFolder.getAttribute("type");
                if (test || "java-test-resource".equals(type)) {
                    continue;
                }
                if ("java-resource".equals(type)) {
                    config.addResourceDir(folder);
                } else {
                    config.addSourceDir(folder);
                }
            }
        }
        config.setModuleDir(contentRoot != null ? contentRoot : moduleDir);

        // 输出目录
        Element output = XmlUtils.child(rootManager, "output");
        if (output != null && !output.getAttribute("url").isEmpty()) {
            config.setClassOutPutDir(toLocalPath(output.getAttribute("url"), moduleDir, localRepoRoot));
        } else if ("true".equals(rootManager.getAttribute("inherit-compiler-output"))
                || output == null) {
            String projectOutput = readProjectOutput(localRepoRoot);
            String base = projectOutput != null ? projectOutput : new File(localRepoRoot, "out").getAbsolutePath();
            config.setClassOutPutDir(new File(base, "production" + File.separator + moduleName).getAbsolutePath());
        }

        // JDK、模块依赖、库
        for (Element entry : XmlUtils.children(rootManager, "orderEntry")) {
            String type = entry.getAttribute("type");
            String scope = entry.getAttribute("scope");
            if ("TEST".equals(scope)) {
                continue;
            }
            switch (type) {
                case "jdk":
                    config.setJdkName(entry.getAttribute("jdkName"));
                    break;
                case "module":
                    config.getDependencyKeys().add("idea:" + entry.getAttribute("module-name"));
                    break;
                case "module-library":
                    for (String path : libraryRoots(XmlUtils.child(entry, "library"), moduleDir, localRepoRoot)) {
                        config.addLibraryPath(path);
                    }
                    break;
                case "library":
                    if ("project".equals(entry.getAttribute("level"))) {
                        for (String path : projectLibraryRoots(localRepoRoot, entry.getAttribute("name"))) {
                            config.addLibraryPath(path);
                        }
                    }
                    break;
                default:
                    break;
            }
        }
        return config;
    }

    /**
     * .idea/misc.xml 中 ProjectRootManager 的 output（项目级编译输出目录）
     */
    private String readProjectOutput(String localRepoRoot) {
        Element rootManager = readProjectRootManager(localRepoRoot);
        Element output = XmlUtils.child(rootManager, "output");
        if (output == null || output.getAttribute("url").isEmpty()) {
            return null;
        }
        return toLocalPath(output.getAttribute("url"), null, localRepoRoot);
    }

    /**
     * 项目级库：.idea/libraries/*.xml 中名称匹配的库
     */
    private List<String> projectLibraryRoots(String localRepoRoot, String libraryName) {
        File dir = new File(localRepoRoot, ".idea" + File.separator + "libraries");
        File[] files = dir.listFiles((d, name) -> name.endsWith(".xml"));
        if (files == null) {
            return Collections.emptyList();
        }
        for (File file : files) {
            try {
                Document document = XmlUtils.parse(file);
                NodeList libraries = document.getElementsByTagName("library");
                for (int i = 0; i < libraries.getLength(); i++) {
                    Element library = (Element) libraries.item(i);
                    if (libraryName.equals(library.getAttribute("name"))) {
                        return libraryRoots(library, null, localRepoRoot);
                    }
                }
            } catch (Exception e) {
                log.debug(Messages.log("core.idea.log.libraryFailed"), file, e);
            }
        }
        return Collections.emptyList();
    }

    /**
     * 库的 CLASSES 根：jar://xxx.jar!/ 转为 jar 路径；jarDirectory 转为 目录/*
     */
    private List<String> libraryRoots(Element library, String moduleDir, String localRepoRoot) {
        List<String> result = new ArrayList<>();
        if (library == null) {
            return result;
        }
        Element classes = XmlUtils.child(library, "CLASSES");
        for (Element root : XmlUtils.children(classes, "root")) {
            String path = toLocalPath(root.getAttribute("url"), moduleDir, localRepoRoot);
            if (path != null && !path.isEmpty()) {
                result.add(path);
            }
        }
        for (Element jarDirectory : XmlUtils.children(library, "jarDirectory")) {
            String path = toLocalPath(jarDirectory.getAttribute("url"), moduleDir, localRepoRoot);
            if (path != null && !path.isEmpty()) {
                result.add(path + File.separator + "*");
            }
        }
        return result;
    }

    /**
     * 把 IDEA 的 url（file://$MODULE_DIR$/src、jar://$MAVEN_REPOSITORY$/a.jar!/）转为本机路径
     */
    static String toLocalPath(String url, String moduleDir, String projectDir) {
        if (url == null) {
            return null;
        }
        String path = url;
        if (path.startsWith("file://")) {
            path = path.substring("file://".length());
        } else if (path.startsWith("jar://")) {
            path = path.substring("jar://".length());
            int bang = path.indexOf("!/");
            if (bang >= 0) {
                path = path.substring(0, bang);
            }
        }
        if (moduleDir != null) {
            path = path.replace("$MODULE_DIR$", moduleDir);
        }
        if (projectDir != null) {
            path = path.replace("$PROJECT_DIR$", projectDir);
        }
        path = path.replace("$USER_HOME$", System.getProperty("user.home"));
        path = path.replace("$MAVEN_REPOSITORY$",
                com.easy.deploy.core.reader.maven.MavenEnvironment.localRepository().getAbsolutePath());
        if (path.endsWith("/") && path.length() > 1) {
            path = path.substring(0, path.length() - 1);
        }
        path = path.replace('/', File.separatorChar).replace('\\', File.separatorChar);
        try {
            return new File(path).toPath().normalize().toString();
        } catch (Exception e) {
            return path;
        }
    }

    /**
     * IDEA 语言级别：JDK_1_8 → 8，JDK_17 → 17，JDK_21_PREVIEW → 21
     */
    static String normalizeIdeaLevel(String level) {
        if (level == null || level.isEmpty()) {
            return null;
        }
        String value = level.replace("JDK_", "").replace("_PREVIEW", "").replace("_", ".");
        if (value.startsWith("1.") && value.length() > 2) {
            value = value.substring(2);
        }
        return value;
    }
}
