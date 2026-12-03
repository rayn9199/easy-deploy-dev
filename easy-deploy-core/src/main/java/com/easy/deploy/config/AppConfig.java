package com.easy.deploy.config;

import com.easy.deploy.core.i18n.Messages;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import javax.sql.DataSource;
import java.util.Properties;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Spring配置类
 */
@Configuration
public class AppConfig {

    private static final Logger log = LoggerFactory.getLogger(AppConfig.class);

    @Autowired
    private DeployProperties deployProperties;

    @Value("${spring.datasource.url:jdbc:sqlite:setting.db}")
    private String datasourceUrl;

    @Value("${spring.datasource.driver-class-name:org.sqlite.JDBC}")
    private String driverClassName;

    @Value("${spring.datasource.hikari.pool-name:EasyDeployHikariPool}")
    private String poolName;

    @Value("${spring.datasource.hikari.maximum-pool-size:5}")
    private int maximumPoolSize;

    @Value("${spring.datasource.hikari.minimum-idle:1}")
    private int minimumIdle;

    @Value("${spring.datasource.hikari.connection-timeout:30000}")
    private long connectionTimeout;

    /**
     * 配置SQLite数据源
     */
    @Bean
    public DataSource dataSource() {
        log.info(Messages.log("core.log.datasource"), datasourceUrl, driverClassName);
        HikariConfig config = new HikariConfig();
        config.setJdbcUrl(datasourceUrl);
        config.setDriverClassName(driverClassName);
        config.setPoolName(poolName);
        config.setMaximumPoolSize(maximumPoolSize);
        config.setMinimumIdle(minimumIdle);
        config.setConnectionTimeout(connectionTimeout);

        // SQLite特定配置
        Properties props = new Properties();
        props.setProperty("journal_mode", "WAL");
        props.setProperty("synchronous", "NORMAL");
        config.setDataSourceProperties(props);

        return new HikariDataSource(config);
    }

    /**
     * 线程池配置
     */
    @Bean
    public ExecutorService deployExecutorService() {
        return new ThreadPoolExecutor(
                deployProperties.getThreadPoolCoreSize(),
                deployProperties.getThreadPoolMaxSize(),
                10,
                TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(deployProperties.getThreadPoolQueueCapacity()),
                new ThreadPoolExecutor.CallerRunsPolicy()
        );
    }
}
