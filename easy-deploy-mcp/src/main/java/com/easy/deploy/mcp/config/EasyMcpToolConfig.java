package com.easy.deploy.mcp.config;

import com.easy.deploy.mcp.tool.EasyBackupTool;
import com.easy.deploy.mcp.tool.EasyDeployTool;
import com.easy.deploy.mcp.tool.EasyRemoteReadTool;
import com.easy.deploy.mcp.tool.EasyServerQueryTool;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.modelcontextprotocol.json.jackson2.JacksonMcpJsonMapper;
import io.modelcontextprotocol.spec.McpServerTransportProvider;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * MCP 工具与传输层注册配置
 */
@Configuration
public class EasyMcpToolConfig {

    /**
     * Spring AI 1.0.0：MethodToolCallbackProvider 扫描 @Tool 注解方法，
     * 由 MCP Server 自动装配注册为工具
     */
    @Bean
    public ToolCallbackProvider easyMcpToolCallbackProvider(
            EasyServerQueryTool serverQueryTool,
            EasyRemoteReadTool remoteReadTool,
            EasyDeployTool deployTool,
            EasyBackupTool backupTool) {
        MethodToolCallbackProvider provider = MethodToolCallbackProvider.builder()
                .toolObjects(serverQueryTool, remoteReadTool, deployTool, backupTool)
                .build();
        // @Tool / @ToolParam 的 description 写的是消息键，这里换成当前语言的文字
        return LocalizedToolCallbacks.wrap(provider);
    }

    /**
     * 覆盖 Spring AI 自动装配的默认 stdio 传输层（@ConditionalOnMissingBean 生效）：
     * 修复 MCP SDK 并发响应丢失问题，并强制 stdin UTF-8 解码
     */
    @Bean
    public McpServerTransportProvider stdioServerTransport() {
        return new EasyMcpStdioServerTransportProvider(new JacksonMcpJsonMapper(new ObjectMapper()),
                System.in, System.out);
    }
}
