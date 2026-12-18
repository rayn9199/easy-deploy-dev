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
            description = "mcp.tool.listServers.description")
    public Map<String, Object> listServers() {
        return auditService.audited("list_servers", Collections.emptyMap(),
                hostService::buildServerListResult);
    }
}
