package com.easy.deploy.core.reader.idea;

import com.easy.deploy.core.reader.beans.config.MultiRepositoryConfig;
import com.easy.deploy.core.reader.beans.idea.EasyIdeaConfig;
import com.easy.deploy.core.reader.beans.idea.EasyModuleConfig;
import com.easy.deploy.core.reader.manager.MultiRepoManager;
import com.easy.deploy.core.reader.manager.idea.EasyIdeaGlobalConfigManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import com.easy.deploy.core.reader.constant.IdeaConstant;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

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
        if (currentRepo == null) {
            return new EasyIdeaConfig();
        }
        String localRepoRoot = currentRepo.getRepositoryConfig().getLocalRepoRoot();

        // 读取所有模块的 .iml 文件路径
        List<String> imlFilePathList = new ArrayList<>();
        try {
            imlFilePathList = readModuleXMLList(localRepoRoot);
        } catch (Exception e) {
            log.error("Failed to read module XML from {}", localRepoRoot, e);
        }
        if (imlFilePathList.isEmpty()) {
            return new EasyIdeaConfig();
        }

        EasyIdeaConfig config = new EasyIdeaConfig();
        List<EasyModuleConfig> moduleConfigList = new ArrayList<>();

        // 读取每个模块的配置
        for (String imlFilePath : imlFilePathList) {
            try {
                EasyModuleConfig moduleConfig = readModuleOutputDir(imlFilePath, localRepoRoot);
                if (moduleConfig != null) {
                    moduleConfigList.add(moduleConfig);
                }
            } catch (Exception e) {
                log.error("Failed to read output directory from {} with root {}", imlFilePath, localRepoRoot, e);
            }
        }
        config.setModuleConfigList(moduleConfigList);

        // 兼容单模块：用第一个模块的配置填充顶层字段
        if (!moduleConfigList.isEmpty()) {
            EasyModuleConfig firstModule = moduleConfigList.get(0);
            config.setSourceDir(firstModule.getSourceDir());
            config.setClassOutPutDir(firstModule.getClassOutPutDir());
            config.setLanguageLevel(firstModule.getLanguageLevel());
            config.setJdkName(firstModule.getJdkName());
        }

        if (IdeaConstant.IDEA_INHERITED_JDK.equals(config.getJdkName())) {
            String projectSDK = readProjectSDK(localRepoRoot);
            if (projectSDK != null) {
                config.setJdkName(projectSDK);
                // 同步更新所有模块的 jdkName
                for (EasyModuleConfig moduleConfig : moduleConfigList) {
                    if (IdeaConstant.IDEA_INHERITED_JDK.equals(moduleConfig.getJdkName())) {
                        moduleConfig.setJdkName(projectSDK);
                    }
                }
            }
        }
        if (easyIdeaGlobalConfigManager != null) {
            Map<String, String> jdkMap = easyIdeaGlobalConfigManager.getJdkMap();
            config.setJdkPath(jdkMap.get(config.getJdkName()));
        }
        return config;
    }

    /**
     * 从 module.xml 中读取所有模块的 .iml 文件路径
     * @param localRepoRoot 本地仓库目录
     * @return .iml 文件路径列表（支持多模块）
     */
    private List<String> readModuleXMLList(String localRepoRoot) {
        List<String> imlFilePathList = new ArrayList<>();
        try {
            File modulesXml = new File(localRepoRoot + "\\.idea\\modules.xml");
            if (!modulesXml.exists()) {
                return imlFilePathList;
            }
            // 解析 XML 文件
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            DocumentBuilder builder = factory.newDocumentBuilder();
            Document document = builder.parse(modulesXml);

            // 找到 <component> 节点
            NodeList componentNodes = document.getElementsByTagName("component");
            for (int i = 0; i < componentNodes.getLength(); i++) {
                Node component = componentNodes.item(i);
                if (component.getNodeType() == Node.ELEMENT_NODE) {
                    Element componentElement = (Element) component;

                    // 进一步查找 <modules> 节点
                    NodeList modulesNodes = componentElement.getElementsByTagName("modules");
                    for (int j = 0; j < modulesNodes.getLength(); j++) {
                        Node modulesNode = modulesNodes.item(j);
                        if (modulesNode.getNodeType() == Node.ELEMENT_NODE) {
                            Element modulesElement = (Element) modulesNode;

                            // 找到所有 <module> 节点
                            NodeList moduleNodes = modulesElement.getElementsByTagName("module");
                            for (int k = 0; k < moduleNodes.getLength(); k++) {
                                Node moduleNode = moduleNodes.item(k);
                                if (moduleNode.getNodeType() == Node.ELEMENT_NODE) {
                                    Element moduleElement = (Element) moduleNode;

                                    // 提取 filepath 属性
                                    String imlFilePath = moduleElement.getAttribute("filepath");
                                    imlFilePath = imlFilePath.replace("$PROJECT_DIR$", localRepoRoot);
                                    if (imlFilePath.length() > 0) {
                                        imlFilePathList.add(imlFilePath);
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return imlFilePathList;
    }

    /**
     * 读取项目 sdk
     */
    public String readProjectSDK(String localRepoRoot) {
        File modulesXml = new File(localRepoRoot + "\\.idea\\misc.xml");
        try {
            // 解析 XML 文件
            DocumentBuilder builder = DocumentBuilderFactory.newInstance().newDocumentBuilder();
            Document document = builder.parse(modulesXml);
            NodeList components = document.getElementsByTagName("component");
            for (int i = 0; i < components.getLength(); i++) {
                Node component = components.item(i);
                if (component.getNodeType() == Node.ELEMENT_NODE) {
                    Element componentElement = (Element) component;
                    String projectJdkName = componentElement.getAttribute("project-jdk-name");
                    if (!projectJdkName.isEmpty()) {
                        return projectJdkName;
                    }
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return null;
    }

    /**
     * 读取单个模块的编译路径配置
     * @param imlPath .iml 文件路径
     * @param localRepoRoot 本地仓库根目录
     * @return 模块配置
     */
    private EasyModuleConfig readModuleOutputDir(String imlPath, String localRepoRoot) {
        EasyModuleConfig config = new EasyModuleConfig();
        File imlFile = new File(imlPath);
        // 模块名称 = .iml 文件名（去掉扩展名）
        String moduleName = imlFile.getName();
        if (moduleName.endsWith(".iml")) {
            moduleName = moduleName.substring(0, moduleName.length() - 4);
        }
        config.setModuleName(moduleName);
        // 模块目录 = .iml 文件所在目录
        config.setModuleDir(imlFile.getParent());

        try {
            // 解析 XML 文件
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            DocumentBuilder builder = factory.newDocumentBuilder();
            Document document = builder.parse(imlFile);

            // 找到 <component> 节点
            NodeList components = document.getElementsByTagName("component");
            for (int i = 0; i < components.getLength(); i++) {
                Node component = components.item(i);
                if (component.getNodeType() == Node.ELEMENT_NODE) {
                    Element componentElement = (Element) component;
                    String languageLevel = componentElement.getAttribute("LANGUAGE_LEVEL");
                    languageLevel = languageLevel.replace("JDK_", "").replace("_", ".");
                    log.debug("Module {} language level: {}", moduleName, languageLevel);
                    config.setLanguageLevel(languageLevel);

                    // 查找 <output> 节点
                    NodeList outputs = componentElement.getElementsByTagName("output");
                    for (int j = 0; j < outputs.getLength(); j++) {
                        Node output = outputs.item(j);
                        if (output.getNodeType() == Node.ELEMENT_NODE) {
                            Element outputElement = (Element) output;
                            String url = outputElement.getAttribute("url");
                            if (url.endsWith("/")) {
                                url = url.substring(0, url.lastIndexOf("/"));
                            }
                            url = url.replace("$MODULE_DIR$", config.getModuleDir())
                                    .replace("$PROJECT_DIR$", localRepoRoot)
                                    .replace("file://", "").replace("/", "\\");
                            config.setClassOutPutDir(url);
                        }
                    }
                    NodeList contents = componentElement.getElementsByTagName("content");
                    for (int j = 0; j < contents.getLength(); j++) {
                        Node content = contents.item(j);
                        if (content.getNodeType() == Node.ELEMENT_NODE) {
                            Element contentElement = (Element) content;
                            NodeList sourceFolders = contentElement.getElementsByTagName("sourceFolder");
                            for (int k = 0; k < sourceFolders.getLength(); k++) {
                                Node sourceFolder = sourceFolders.item(k);
                                if (sourceFolder.getNodeType() == Node.ELEMENT_NODE) {
                                    Element sourceFolderElement = (Element) sourceFolder;
                                    String sourceFolderUrl = sourceFolderElement.getAttribute("url");
                                    sourceFolderUrl = sourceFolderUrl.replace("$MODULE_DIR$", config.getModuleDir())
                                            .replace("$PROJECT_DIR$", localRepoRoot)
                                            .replace("file://", "").replace("/", "\\");
                                    String type = sourceFolderElement.getAttribute("type");
                                    if (!"java-resource".equals(type)) {
                                        config.setSourceDir(sourceFolderUrl);
                                    }
                                }
                            }
                        }
                    }

                    config.setJdkName(IdeaConstant.IDEA_INHERITED_JDK);
                    // 模块 jdk
                    NodeList orderEntryList = componentElement.getElementsByTagName("orderEntry");
                    for (int j = 0; j < orderEntryList.getLength(); j++) {
                        Node output = orderEntryList.item(j);
                        if (output.getNodeType() == Node.ELEMENT_NODE) {
                            Element outputElement = (Element) output;
                            String type = outputElement.getAttribute("type");
                            if ("jdk".equals(type)) {
                                config.setJdkName(outputElement.getAttribute("jdkName"));
                            }
                        }
                    }
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        // 如果输出目录未配置，使用默认值
        if (config.getClassOutPutDir() == null) {
            String repoName = localRepoRoot.substring(localRepoRoot.lastIndexOf("\\") + 1);
            config.setClassOutPutDir(localRepoRoot + "\\out\\production\\" + repoName);
        }
        // 如果源码目录未配置，使用模块目录下的 src
        if (config.getSourceDir() == null) {
            config.setSourceDir(config.getModuleDir() + "\\src");
        }
        return config;
    }

}
