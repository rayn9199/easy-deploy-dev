package com.easy.deploy.mcp.config;

import com.easy.deploy.core.deploy.sync.EasySyncDeployService;
import com.easy.deploy.core.ssh.EasySshClient;
import com.easy.deploy.mcp.security.EasyMcpSecurityProperties;
import jakarta.annotation.PostConstruct;
import org.springframework.context.annotation.Configuration;

/**
 * 将 MCP 安全配置中的超时参数应用到 core 共享组件
 */
@Configuration
public class EasyMcpCoreClientConfig {

    private final EasySshClient sshClient;
    private final EasySyncDeployService syncDeployService;
    private final EasyMcpSecurityProperties properties;

    public EasyMcpCoreClientConfig(EasySshClient sshClient,
                                   EasySyncDeployService syncDeployService,
                                   EasyMcpSecurityProperties properties) {
        this.sshClient = sshClient;
        this.syncDeployService = syncDeployService;
        this.properties = properties;
    }

    @PostConstruct
    public void applyTimeouts() {
        sshClient.setConnectTimeoutMs(properties.getSshConnectTimeoutMs());
        syncDeployService.setSshReadTimeoutMs(properties.getSshReadTimeoutMs());
    }
}
