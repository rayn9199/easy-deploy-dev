package com.easy.deploy.mcp.tool;

import com.easy.deploy.core.deploy.sync.EasySyncDeployService;
import com.easy.deploy.core.deploy.sync.EasySyncDeployResult;
import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.easy.deploy.mcp.audit.EasyMcpAuditService;
import com.easy.deploy.mcp.security.EasyMcpSecurityGuard;
import com.easy.deploy.mcp.service.EasyMcpHostService;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 部署工具（核心写操作）
 * 安全带设计：默认 dryRun 预演；正式执行先备份后上传，可用 rollback 回滚
 */
@Component
public class EasyDeployTool {

    private final EasyMcpHostService hostService;
    private final EasySyncDeployService deployService;
    private final EasyMcpSecurityGuard securityGuard;
    private final EasyMcpAuditService auditService;

    public EasyDeployTool(EasyMcpHostService hostService,
                          EasySyncDeployService deployService,
                          EasyMcpSecurityGuard securityGuard,
                          EasyMcpAuditService auditService) {
        this.hostService = hostService;
        this.deployService = deployService;
        this.securityGuard = securityGuard;
        this.auditService = auditService;
    }

    @Tool(name = "deploy_files",
            description = "mcp.tool.deployFiles.description")
    public Map<String, Object> deployFiles(
            @ToolParam(required = true, description = "mcp.tool.param.host") String host,
            @ToolParam(required = true, description = "mcp.tool.deployFiles.param.localFiles") List<String> localFiles,
            @ToolParam(required = true, description = "mcp.tool.deployFiles.param.remoteDir") String remoteDir,
            @ToolParam(required = false, description = "mcp.tool.deployFiles.param.dryRun") Boolean dryRun) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("host", host);
        params.put("localFiles", localFiles);
        params.put("remoteDir", remoteDir);
        params.put("dryRun", dryRun);
        return auditService.audited("deploy_files", params,
                () -> doDeployFiles(host, localFiles, remoteDir, dryRun));
    }

    /** Use the already authorized host, without resolving a display name again. */
    public EasySyncDeployResult deployScoped(HostServerConfig host, List<String> files, String dir, boolean dryRun) {
        return deployService.deploy(host, files, securityGuard.checkWritePathAllowed(dir), dryRun, true);
    }

    private Map<String, Object> doDeployFiles(String host, List<String> localFiles, String remoteDir, Boolean dryRun) {
        HostServerConfig hostConfig = hostService.resolveHost(host);
        // 写路径黑名单校验（core同步部署核心不做安全策略，由入口层负责）
        String targetDir = securityGuard.checkWritePathAllowed(remoteDir);
        // 安全带默认值：不传 dryRun 时按预演处理
        boolean isDryRun = dryRun == null || dryRun;
        return deployService.deploy(hostConfig, localFiles, targetDir, isDryRun).toMap();
    }
}
