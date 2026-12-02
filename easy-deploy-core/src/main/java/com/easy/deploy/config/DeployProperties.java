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
}