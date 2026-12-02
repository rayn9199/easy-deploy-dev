package com.easy.deploy.core.reader.manager.idea;

import com.easy.deploy.core.reader.beans.idea.EasyIdeaConfig;
import com.easy.deploy.core.reader.beans.idea.EasyModuleConfig;
import com.easy.deploy.core.reader.idea.EasyIdeaConfigReader;
import com.easy.deploy.core.reader.manager.MultiRepoManager;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.DependsOn;
import org.springframework.stereotype.Service;

import java.io.File;
import java.util.List;
import java.util.Map;

/**
 * IDEA 项目配置管理器
 * Spring Bean 管理
 */
@Service
@DependsOn({"easyDatabaseInit", "easyIdeaGlobalConfigManager", "multiRepoManager"})
public class EasyIdeaProjectConfigManager {

    EasyIdeaConfig easyIdeaConfig;

    @Autowired
    private MultiRepoManager multiRepoManager;

    @Autowired
    private EasyIdeaGlobalConfigManager easyIdeaGlobalConfigManager;

    public EasyIdeaProjectConfigManager() {
    }

    @PostConstruct
    public void init() {
        EasyIdeaConfigReader reader = new EasyIdeaConfigReader(multiRepoManager, easyIdeaGlobalConfigManager);
        this.easyIdeaConfig = reader.read();
        if (easyIdeaGlobalConfigManager != null && this.easyIdeaConfig != null) {
            Map<String, String> jdkMap = easyIdeaGlobalConfigManager.getJdkMap();
            if (jdkMap != null) {
                this.easyIdeaConfig.setJdkPath(jdkMap.get(this.easyIdeaConfig.getJdkName()));
            }
        }
    }

    public EasyIdeaConfig getEasyIdeaConfig() {
        return easyIdeaConfig;
    }

    /**
     * 根据源文件路径查找所属的模块配置
     * 通过判断源文件路径是否以模块的 sourceDir 为前缀来匹配
     *
     * @param sourceFilePath 源文件绝对路径
     * @return 匹配的模块配置，未匹配到返回 null
     */
    public EasyModuleConfig findModuleConfig(String sourceFilePath) {
        if (easyIdeaConfig == null || sourceFilePath == null) {
            return null;
        }
        List<EasyModuleConfig> moduleConfigList = easyIdeaConfig.getModuleConfigList();
        if (moduleConfigList == null || moduleConfigList.isEmpty()) {
            return null;
        }
        // 优先匹配 sourceDir 前缀最长的模块（最精确匹配）
        EasyModuleConfig bestMatch = null;
        int bestMatchLen = 0;
        String normalizedPath = sourceFilePath.replace("/", File.separator);
        for (EasyModuleConfig moduleConfig : moduleConfigList) {
            String sourceDir = moduleConfig.getSourceDir();
            if (sourceDir == null || sourceDir.isEmpty()) {
                continue;
            }
            String normalizedSourceDir = sourceDir.replace("/", File.separator);
            if (!normalizedSourceDir.endsWith(File.separator)) {
                normalizedSourceDir = normalizedSourceDir + File.separator;
            }
            if (normalizedPath.startsWith(normalizedSourceDir) && normalizedSourceDir.length() > bestMatchLen) {
                bestMatch = moduleConfig;
                bestMatchLen = normalizedSourceDir.length();
            }
        }
        return bestMatch;
    }

    public void refresh() {
        init();
    }
}
