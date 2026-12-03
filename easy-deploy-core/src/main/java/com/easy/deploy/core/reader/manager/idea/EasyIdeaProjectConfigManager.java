package com.easy.deploy.core.reader.manager.idea;

import com.easy.deploy.core.i18n.Messages;

import com.easy.deploy.core.reader.beans.idea.EasyIdeaConfig;
import com.easy.deploy.core.reader.beans.idea.EasyModuleConfig;
import com.easy.deploy.core.reader.beans.idea.ModuleFileLocation;
import com.easy.deploy.core.reader.idea.EasyIdeaConfigReader;
import com.easy.deploy.core.reader.manager.MultiRepoManager;
import com.easy.deploy.core.reader.maven.MavenClasspathResolver;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.DependsOn;
import org.springframework.stereotype.Service;

import java.io.File;
import java.util.List;
import java.util.Map;

/**
 * 项目模块配置管理器
 * Spring Bean 管理
 */
@Service
@DependsOn({"easyDatabaseInit", "easyIdeaGlobalConfigManager", "multiRepoManager"})
public class EasyIdeaProjectConfigManager {

    private static final Logger log = LoggerFactory.getLogger(EasyIdeaProjectConfigManager.class);

    private volatile EasyIdeaConfig easyIdeaConfig;

    @Autowired
    private MultiRepoManager multiRepoManager;

    @Autowired
    private EasyIdeaGlobalConfigManager easyIdeaGlobalConfigManager;

    public EasyIdeaProjectConfigManager() {
    }

    @PostConstruct
    public void init() {
        EasyIdeaConfigReader reader = new EasyIdeaConfigReader(multiRepoManager, easyIdeaGlobalConfigManager);
        EasyIdeaConfig config;
        try {
            config = reader.read();
        } catch (Exception e) {
            log.error(Messages.log("core.idea.log.projectFailed"), e);
            config = new EasyIdeaConfig();
        }
        if (easyIdeaGlobalConfigManager != null && config != null) {
            Map<String, String> jdkMap = easyIdeaGlobalConfigManager.getJdkMap();
            if (jdkMap != null && config.getJdkName() != null) {
                config.setJdkPath(jdkMap.get(config.getJdkName()));
            }
        }
        this.easyIdeaConfig = config;
        if (config != null) {
            for (EasyModuleConfig module : config.getModuleConfigList()) {
                log.info(Messages.log("core.idea.log.module"), module);
            }
        }
    }

    public EasyIdeaConfig getEasyIdeaConfig() {
        return easyIdeaConfig;
    }

    /**
     * IDEA 中 JDK 名称对应的 JDK 目录，没有返回 null
     */
    public String getJdkPath(String jdkName) {
        if (jdkName == null || easyIdeaGlobalConfigManager == null) {
            return null;
        }
        Map<String, String> jdkMap = easyIdeaGlobalConfigManager.getJdkMap();
        return jdkMap == null ? null : jdkMap.get(jdkName);
    }

    /**
     * 根据源文件路径查找所属的模块配置（只匹配源码目录，兼容旧接口）
     */
    public EasyModuleConfig findModuleConfig(String sourceFilePath) {
        ModuleFileLocation location = locate(sourceFilePath);
        if (location == null || location.getKind() != ModuleFileLocation.Kind.SOURCE) {
            return null;
        }
        return location.getModule();
    }

    /**
     * 查找文件在哪个模块的哪个目录下
     * 依次匹配所有模块的源码目录、资源目录、web 目录，取路径最长（最精确）的目录。
     * 嵌套模块（父模块目录包含子模块目录）也能正确区分。
     *
     * @param filePath 文件绝对路径
     * @return 位置；不在任何模块目录下返回 null
     */
    public ModuleFileLocation locate(String filePath) {
        EasyIdeaConfig config = easyIdeaConfig;
        if (config == null) {
            return null;
        }
        return locate(config.getModuleConfigList(), filePath);
    }

    public static ModuleFileLocation locate(List<EasyModuleConfig> modules, String filePath) {
        if (modules == null || modules.isEmpty() || filePath == null) {
            return null;
        }
        String path = normalize(filePath);
        ModuleFileLocation best = null;
        int bestLen = -1;
        for (EasyModuleConfig module : modules) {
            for (String dir : module.getSourceDirs()) {
                int len = matchLength(path, dir);
                if (len > bestLen) {
                    best = new ModuleFileLocation(module, ModuleFileLocation.Kind.SOURCE, dir, relative(path, dir));
                    bestLen = len;
                }
            }
            for (String dir : module.getResourceDirs()) {
                int len = matchLength(path, dir);
                if (len > bestLen) {
                    best = new ModuleFileLocation(module, ModuleFileLocation.Kind.RESOURCE, dir, relative(path, dir));
                    bestLen = len;
                }
            }
            String webapp = module.getWebappDir();
            if (webapp != null) {
                int len = matchLength(path, webapp);
                if (len > bestLen) {
                    best = new ModuleFileLocation(module, ModuleFileLocation.Kind.WEBAPP, webapp, relative(path, webapp));
                    bestLen = len;
                }
            }
        }
        return best;
    }

    /**
     * 查找文件所在的模块（按模块目录匹配，不要求在源码/资源目录下）
     */
    public EasyModuleConfig findModuleByDir(String filePath) {
        EasyIdeaConfig config = easyIdeaConfig;
        if (config == null || filePath == null) {
            return null;
        }
        String path = normalize(filePath);
        EasyModuleConfig best = null;
        int bestLen = -1;
        for (EasyModuleConfig module : config.getModuleConfigList()) {
            int len = matchLength(path, module.getModuleDir());
            if (len > bestLen) {
                best = module;
                bestLen = len;
            }
        }
        return best;
    }

    private static int matchLength(String path, String dir) {
        if (dir == null || dir.isEmpty()) {
            return -1;
        }
        String prefix = normalize(dir);
        if (!prefix.endsWith(File.separator)) {
            prefix = prefix + File.separator;
        }
        return path.startsWith(prefix) ? prefix.length() : -1;
    }

    private static String relative(String path, String dir) {
        String prefix = normalize(dir);
        if (!prefix.endsWith(File.separator)) {
            prefix = prefix + File.separator;
        }
        return path.substring(prefix.length()).replace(File.separatorChar, '/');
    }

    private static String normalize(String path) {
        return path.replace('/', File.separatorChar).replace('\\', File.separatorChar);
    }

    public void refresh() {
        MavenClasspathResolver.clearCache();
        init();
    }
}
