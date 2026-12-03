package com.easy.deploy.core.reader.idea;

import com.easy.deploy.core.i18n.Messages;

import com.easy.deploy.core.reader.beans.idea.EasyIdeaVersion;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import com.easy.deploy.core.reader.constant.IdeaConstant;
import com.easy.deploy.core.util.OsUtils;
import com.easy.deploy.core.util.XmlUtils;

import java.io.File;
import java.util.*;

public class EasyIdeaGlobalConfigReader {

    private static final Logger log = LoggerFactory.getLogger(EasyIdeaGlobalConfigReader.class);
    private static String userHome = System.getProperty("user.home");

    public static Map<String, EasyIdeaVersion> readIdeaVersions() {
        Map<String, EasyIdeaVersion> ideaVersionMap = new HashMap<>();
        // Windows: %APPDATA%/JetBrains；macOS: ~/Library/Application Support/JetBrains；Linux: ~/.config/JetBrains
        File ideaConfDir = OsUtils.jetBrainsConfigDir();
        File[] subDirs = ideaConfDir.listFiles();
        if (subDirs == null) {
            return ideaVersionMap;
        }
        for (File subDir: subDirs) {
            String versionName = subDir.getName();
            if (subDir.isFile() || (!versionName.contains("IntelliJIdea") && !versionName.contains("IdeaIC")
                    && !versionName.contains("IdeaIU"))) {
                continue;
            }
            EasyIdeaVersion version = new EasyIdeaVersion();
            version.setName(versionName);
            version.setPath(subDir.getAbsolutePath());
            version.setSort(-subDir.lastModified());
            ideaVersionMap.put(versionName, version);
        }
        return ideaVersionMap;
    }

    /**
     * 读取jdk相关配置 包括名称和路径
     */
    public static Map<String, String> readJdkMap(String ideaAbsPath) {
        Map<String, String> jdkMap = new HashMap<>();

        File modulesXml = new File(ideaAbsPath, "options" + File.separator + "jdk.table.xml");
        if (!modulesXml.isFile()) {
            return jdkMap;
        }
        try {
            Document document = XmlUtils.parse(modulesXml);
            NodeList componentNodeList = document.getElementsByTagName("component");
            if (componentNodeList.getLength() == 0) {
                return jdkMap;
            }
            Node component = componentNodeList.item(0);
            if (component.getNodeType() != Node.ELEMENT_NODE) {
                return jdkMap;
            }
            Element componentElement = (Element) component;
            NodeList jdkElements = componentElement.getElementsByTagName("jdk");
            for (int j = 0; j < jdkElements.getLength(); j ++) {
                Node jdkNode = jdkElements.item(j);
                if (jdkNode.getNodeType() != Node.ELEMENT_NODE) {
                    continue;
                }
                Element jdkElement = (Element) jdkNode;
                String jdkType = getChildNodeAttribute(jdkElement, "type", "value");
                if (!IdeaConstant.IDEA_JAVA_JDK_TYPE.equals(jdkType)) {
                    continue;
                }
                String jdkName = getChildNodeAttribute(jdkElement, "name", "value");
                if (jdkName == null) {
                    continue;
                }
                String jdkPath = getChildNodeAttribute(jdkElement, "homePath", "value");
                if (jdkPath == null) {
                    continue;
                }
                jdkPath = jdkPath.replace("$USER_HOME$", userHome).replace('/', File.separatorChar);
                jdkMap.put(jdkName, jdkPath);
            }

        } catch (Exception e) {
            log.warn(Messages.log("core.idea.log.jdkTableFailed"), modulesXml, e);
        }
        return jdkMap;
    }

    public static String getChildNodeAttribute(Element parentElement, String childNodeName, String attribute) {
        NodeList nameNodeList = parentElement.getElementsByTagName(childNodeName);
        if (nameNodeList.getLength() == 0) {
            return null;
        }
        Node nameNode = nameNodeList.item(0);
        if (nameNode.getNodeType() != Node.ELEMENT_NODE) {
            return null;
        }
        Element nameElement = (Element) nameNode;
        return nameElement.getAttribute(attribute);
    }

    public static void main() {
//        Map<String, String> jdkMap = readJdkMap();
//        Collection<String> values = jdkMap.values();
//        System.out.println(values);
//
//        System.out.println(System.getProperty("user.home"));
    }
}
