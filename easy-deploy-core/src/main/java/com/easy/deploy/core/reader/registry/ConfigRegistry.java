package com.easy.deploy.core.reader.registry;

import com.easy.deploy.core.reader.beans.config.MultiEnvHostServerConfig;
import com.easy.deploy.core.reader.beans.config.MultiRepositoryConfig;
import com.easy.deploy.core.reader.config.HostConfigReader;
import com.easy.deploy.core.reader.config.RepoConfigReader;
import com.easy.deploy.core.reader.interfaces.IConfigReader;
import com.easy.deploy.core.global.event.constant.EasyEventConstant;
import com.easy.deploy.core.global.event.bean.EasyResult;
import com.easy.deploy.core.global.event.manager.EasyNoticeEventManager;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.DependsOn;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 配置管理
 * Spring Bean管理
 */
@Component
@DependsOn({"easyDatabaseInit", "credentialMigration"})
public class ConfigRegistry {

    private static final Logger log = LoggerFactory.getLogger(ConfigRegistry.class);

    private static ConfigRegistry registry;

    private Map<String, MultiRepositoryConfig> repoConfigMap;

    private Map<String, MultiEnvHostServerConfig> hostServerConfigMap;

    @Autowired
    private RepoConfigReader repoConfigReader;

    @Autowired
    private HostConfigReader hostConfigReader;

    /**
     * @deprecated 使用Spring依赖注入代替
     */
    @Deprecated
    public static ConfigRegistry getInstance() {
        return registry;
    }

    public ConfigRegistry() {
        registry = this;
    }

    @PostConstruct
    public void init() {
        this.repoConfigMap = repoConfigReader.read();
        this.hostServerConfigMap = hostConfigReader.read();
    }

    /**
     * 刷新配置
     * @return true-刷新成功 false-刷新失败
     */
    public boolean refresh() {
        boolean success = false;
        try {
            init();
            success = true;
        } catch (Exception e) {
            e.printStackTrace();
        }
        return success;
    }

    public Map<String, MultiRepositoryConfig> getRepoConfigMap() {
        return repoConfigMap;
    }

    public Map<String, MultiEnvHostServerConfig> getHostServerConfigMap() {
        return hostServerConfigMap;
    }
}
