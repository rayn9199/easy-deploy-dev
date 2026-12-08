package com.easy.deploy.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 部署相关配置属性
 */
@Component
@ConfigurationProperties(prefix = "easy-deploy")
public class DeployProperties {
    /**
     * 更新文件路径
     */
    private String updateFilePath = "classpath:update.sql";

    /**
     * 线程池核心大小
     */
    private int threadPoolCoreSize = 5;

    /**
     * 线程池最大大小
     */
    private int threadPoolMaxSize = 10;

    /**
     * 线程池队列容量
     */
    private int threadPoolQueueCapacity = 20;

    /**
     * 数据库连接超时时间（秒）
     */
    private int connectionTimeout = 30;

    /**
     * 是否启用详细日志
     */
    private boolean enableDetailedLogs = false;

    /**
     * 单台主机的文件上传/变更检测并发数（每个并发一个独立SFTP通道）
     */
    private int uploadConcurrency = 4;

    /**
     * 备份保留天数，超过该天数的备份任务可被清理
     */
    private int backupRetentionDays = 30;

    /**
     * 每台主机至少保留的最新备份任务数（即使超期也保留）
     */
    private int backupKeepMinCount = 10;

    /**
     * Agent 通道等待任务结果的超时时间（秒）
     */
    private int agentResultTimeoutSeconds = 120;

    // Getter和Setter方法
    public String getUpdateFilePath() {
        return updateFilePath;
    }

    public void setUpdateFilePath(String updateFilePath) {
        this.updateFilePath = updateFilePath;
    }

    public int getThreadPoolCoreSize() {
        return threadPoolCoreSize;
    }

    public void setThreadPoolCoreSize(int threadPoolCoreSize) {
        this.threadPoolCoreSize = threadPoolCoreSize;
    }

    public int getThreadPoolMaxSize() {
        return threadPoolMaxSize;
    }

    public void setThreadPoolMaxSize(int threadPoolMaxSize) {
        this.threadPoolMaxSize = threadPoolMaxSize;
    }

    public int getThreadPoolQueueCapacity() {
        return threadPoolQueueCapacity;
    }

    public void setThreadPoolQueueCapacity(int threadPoolQueueCapacity) {
        this.threadPoolQueueCapacity = threadPoolQueueCapacity;
    }

    public int getConnectionTimeout() {
        return connectionTimeout;
    }

    public void setConnectionTimeout(int connectionTimeout) {
        this.connectionTimeout = connectionTimeout;
    }

    public boolean isEnableDetailedLogs() {
        return enableDetailedLogs;
    }

    public void setEnableDetailedLogs(boolean enableDetailedLogs) {
        this.enableDetailedLogs = enableDetailedLogs;
    }

    public int getUploadConcurrency() {
        return uploadConcurrency;
    }

    public void setUploadConcurrency(int uploadConcurrency) {
        this.uploadConcurrency = uploadConcurrency;
    }

    public int getBackupRetentionDays() {
        return backupRetentionDays;
    }

    public void setBackupRetentionDays(int backupRetentionDays) {
        this.backupRetentionDays = backupRetentionDays;
    }

    public int getBackupKeepMinCount() {
        return backupKeepMinCount;
    }

    public void setBackupKeepMinCount(int backupKeepMinCount) {
        this.backupKeepMinCount = backupKeepMinCount;
    }

    public int getAgentResultTimeoutSeconds() {
        return agentResultTimeoutSeconds;
    }

    public void setAgentResultTimeoutSeconds(int agentResultTimeoutSeconds) {
        this.agentResultTimeoutSeconds = agentResultTimeoutSeconds;
    }
}