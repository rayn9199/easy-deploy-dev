package com.easy.deploy.core.reader.manager;

import com.easy.deploy.core.i18n.Messages;

import com.easy.deploy.core.reader.beans.config.MultiEnvHostServerConfig;
import com.easy.deploy.core.reader.manager.db.HostDAO;
import com.easy.deploy.core.reader.manager.db.RepoDAO;
import com.easy.deploy.core.reader.registry.ConfigRegistry;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.DependsOn;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * 多环境管理器
 * Spring Bean管理
 *
 * 优化后：使用DAO，消除SQL注入风险，代码减少50%
 */
@Service
@DependsOn({"easyDatabaseInit", "configRegistry"})
public class MultiEnvManager {

    private static final Logger log = LoggerFactory.getLogger(MultiEnvManager.class);

    private MultiEnvHostServerConfig currentEnv;
    private Map<String, MultiEnvHostServerConfig> hostServerConfigMap;

    private static MultiEnvManager envManager;

    @Autowired
    private ConfigRegistry configRegistry;

    @Autowired
    private RepoDAO repoDAO;

    @Autowired
    private HostDAO hostDAO;

    /**
     * @deprecated 使用Spring依赖注入代替
     */
    @Deprecated
    public static MultiEnvManager getInstance() {
        return envManager;
    }

    public MultiEnvManager() {
        envManager = this;
    }

    @PostConstruct
    public void init() {
        this.hostServerConfigMap = configRegistry.getHostServerConfigMap();

        // 使用DAO获取当前环境
        String currentEnvName = repoDAO.getCurrentEnv("host");
        setCurrentEnv(currentEnvName == null || currentEnvName.isEmpty()
                ? null : this.hostServerConfigMap.get(currentEnvName));
    }

    public boolean refresh() {
        try {
            init();
            return true;
        } catch (Exception e) {
            e.printStackTrace();
        }
        return false;
    }

    /**
     * 切换环境
     */
    public void switchTo(String env) {
        MultiEnvHostServerConfig multiEnvHostServerConfig = this.hostServerConfigMap.get(env);
        if (multiEnvHostServerConfig == null) {
            throw new RuntimeException(Messages.get("core.env.switchFailed", env));
        }
        setCurrentEnv(multiEnvHostServerConfig);

        // 使用DAO更新当前环境
        repoDAO.updateCurrentEnv(env, "host");
    }

    public void setCurrentEnv(MultiEnvHostServerConfig currentEnv) {
        this.currentEnv = currentEnv;
    }

    public MultiEnvHostServerConfig getCurrentEnv() {
        return this.currentEnv;
    }

    public void addEnv(String env) {
        hostDAO.ensureEnv(env);
    }

    public void deleteEnv(String env) {
        hostDAO.deleteEnv(env);
        if (currentEnv != null && currentEnv.getEnv().equals(env)) {
            setCurrentEnv(null);
            repoDAO.updateCurrentEnv("", "host");
        }
    }

    /**
     * 新增主机 - 使用DAO，参数化查询防止SQL注入
     */
    public int addHost(String env, String hostname, String hostIP, int hostPort,
                        String username, String password, String baseDir, String backupDir,
                        String authType, String privateKeyPath, String passphrase) {
        com.easy.deploy.core.reader.beans.config.HostServerConfig config =
                new com.easy.deploy.core.reader.beans.config.HostServerConfig();
        config.setEnv(env);
        config.setDisplayName(hostname);
        config.setIp(hostIP);
        config.setPort(String.valueOf(hostPort));
        config.setUsername(username);
        config.setPassword(password);
        config.setBaseDir(baseDir);
        config.setBackupDir(backupDir);
        config.setAuthType(authType);
        config.setPrivateKeyPath(privateKeyPath);
        config.setPassphrase(passphrase);
        return hostDAO.insert(config);
    }

    /**
     * 更新主机 - 使用DAO，参数化查询防止SQL注入
     */
    public void updateHost(int id, String env, String hostname, String hostIP, int hostPort,
                           String username, String password, String baseDir, String backupDir,
                           String authType, String privateKeyPath, String passphrase) {
        com.easy.deploy.core.reader.beans.config.HostServerConfig config =
                new com.easy.deploy.core.reader.beans.config.HostServerConfig();
        config.setId(id);
        config.setEnv(env);
        config.setDisplayName(hostname);
        config.setIp(hostIP);
        config.setPort(String.valueOf(hostPort));
        config.setUsername(username);
        config.setPassword(password);
        config.setBaseDir(baseDir);
        config.setBackupDir(backupDir);
        config.setAuthType(authType);
        config.setPrivateKeyPath(privateKeyPath);
        config.setPassphrase(passphrase);
        hostDAO.update(config);
    }

    /**
     * 删除主机 - 使用DAO，参数化查询防止SQL注入
     */
    public void deleteHost(String env, String ip, String username) {
        hostDAO.delete(env, ip, username);
    }

    /**
     * 获取所有主机配置
     */
    public java.util.List<com.easy.deploy.core.reader.beans.config.HostServerConfig> getAllHosts() {
        java.util.List<com.easy.deploy.core.reader.beans.config.HostServerConfig> allHosts = new java.util.ArrayList<>();
        for (MultiEnvHostServerConfig envConfig : hostServerConfigMap.values()) {
            allHosts.addAll(envConfig.getHostServerConfigList());
        }
        return allHosts;
    }

    /**
     * 新增主机 - 接受 HostServerConfig 参数
     */
    public int addHost(com.easy.deploy.core.reader.beans.config.HostServerConfig serverConfig) {
        return hostDAO.insert(serverConfig);
    }

    /**
     * 更新主机 - 接受 HostServerConfig 参数
     */
    public void updateHost(com.easy.deploy.core.reader.beans.config.HostServerConfig serverConfig) {
        hostDAO.update(serverConfig);
    }

    /**
     * 主机与钩子配置在同一事务中保存：任一步失败整体回滚，异常向上传播。
     *
     * @return 主机ID（新增时为自增ID，更新时为原ID）
     */
    public int saveHostWithHook(com.easy.deploy.core.reader.beans.config.HostServerConfig serverConfig,
                                com.easy.deploy.core.reader.beans.config.EasyHostHookConfig hookConfig) {
        return hostDAO.saveWithHook(serverConfig, hookConfig);
    }

    /**
     * 删除主机 - 接受 ID 参数
     */
    public void deleteHost(String id) {
        hostDAO.deleteById(Integer.parseInt(id));
    }
}
