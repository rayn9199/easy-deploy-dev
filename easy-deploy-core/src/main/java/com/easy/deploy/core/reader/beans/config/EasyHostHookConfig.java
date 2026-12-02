package com.easy.deploy.core.reader.beans.config;

/**
 * 主机钩子配置
 * 对应 easy_host_hook 表，独立于 easy_host 表存储，保证旧配置兼容
 */
public class EasyHostHookConfig {

    /**
     * 默认钩子超时时间（秒）
     */
    public static final int DEFAULT_TIMEOUT_SECONDS = 120;

    private int id;

    /**
     * 关联的主机ID（easy_host.id）
     */
    private int hostId;

    /**
     * 前置钩子命令（本地执行，如 mvn package），备份前执行，失败中止部署
     */
    private String preHook;

    /**
     * 后置钩子命令（远程SSH执行，如 systemctl restart xxx），全部文件上传完成后执行
     */
    private String postHook;

    /**
     * 钩子执行超时时间（秒）
     */
    private int hookTimeoutSeconds = DEFAULT_TIMEOUT_SECONDS;

    /**
     * 是否开启增量同步（只上传有变化的文件），默认开启
     */
    private boolean incrementalSyncEnabled = true;

    public EasyHostHookConfig() {
    }

    public EasyHostHookConfig(int hostId) {
        this.hostId = hostId;
    }

    public int getId() {
        return id;
    }

    public void setId(int id) {
        this.id = id;
    }

    public int getHostId() {
        return hostId;
    }

    public void setHostId(int hostId) {
        this.hostId = hostId;
    }

    public String getPreHook() {
        return preHook;
    }

    public void setPreHook(String preHook) {
        this.preHook = preHook;
    }

    public String getPostHook() {
        return postHook;
    }

    public void setPostHook(String postHook) {
        this.postHook = postHook;
    }

    public int getHookTimeoutSeconds() {
        return hookTimeoutSeconds;
    }

    public void setHookTimeoutSeconds(int hookTimeoutSeconds) {
        this.hookTimeoutSeconds = hookTimeoutSeconds;
    }

    public boolean isIncrementalSyncEnabled() {
        return incrementalSyncEnabled;
    }

    public void setIncrementalSyncEnabled(boolean incrementalSyncEnabled) {
        this.incrementalSyncEnabled = incrementalSyncEnabled;
    }

    /**
     * 是否配置了前置钩子
     */
    public boolean hasPreHook() {
        return preHook != null && !preHook.trim().isEmpty();
    }

    /**
     * 是否配置了后置钩子
     */
    public boolean hasPostHook() {
        return postHook != null && !postHook.trim().isEmpty();
    }
}
