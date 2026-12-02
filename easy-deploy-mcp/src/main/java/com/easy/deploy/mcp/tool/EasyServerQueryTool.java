package com.easy.deploy.mcp.tool;

import com.easy.deploy.mcp.audit.EasyMcpAuditService;
import com.easy.deploy.mcp.service.EasyMcpHostService;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.Map;

/**
 * 服务器查询工具
 */
@Component
public class EasyServerQueryTool {

    private final EasyMcpHostService hostService;
    private final EasyMcpAuditService auditService;

    public EasyServerQueryTool(EasyMcpHostService hostService, EasyMcpAuditService auditService) {
        this.hostService = hostService;
        this.auditService = auditService;
    }

    @Tool(name = "list_servers",
            description = "列出 EasyDeploy 配置的所有环境分组和服务器（displayName、IP、端口、用户名、项目根目录baseDir、备份目录backupDir）。密码等敏感信息不会返回。其他工具的 host 参数请使用此处返回的 displayName 或 IP。")
    public Map<String, Object> listServers() {
        return auditService.audited("list_servers", Collections.emptyMap(),
                hostService::buildServerListResult);
    }
}
