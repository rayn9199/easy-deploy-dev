package com.easy.deploy.mcp.tool;

import com.easy.deploy.core.deploy.sync.EasySyncDeployService;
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
            description = "将本地文件部署到远程服务器目录。dryRun=true（默认）只返回变更计划（文件→远程目标路径、大小），不连接服务器、不做任何写操作；dryRun=false 时先自动备份将被覆盖的远程文件（写入备份账本，可用 rollback 回滚），再SFTP上传。目标目录受路径黑名单保护（/etc、/usr、/bin、/sbin、/boot、/ 禁止写入）。")
    public Map<String, Object> deployFiles(
            @ToolParam(required = true, description = "目标服务器：list_servers 返回的 displayName 或 IP（同名多机时用 ip:port:username）") String host,
            @ToolParam(required = true, description = "本地文件绝对路径列表，如 [\"D:/build/app.jar\"]") List<String> localFiles,
            @ToolParam(required = true, description = "远程目标目录绝对路径，如 /opt/app/lib（黑名单路径禁止写入）") String remoteDir,
            @ToolParam(required = false, description = "是否仅预演不执行，默认 true；确认计划无误后显式传 false 才会真正部署") Boolean dryRun) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("host", host);
        params.put("localFiles", localFiles);
        params.put("remoteDir", remoteDir);
        params.put("dryRun", dryRun);
        return auditService.audited("deploy_files", params,
                () -> doDeployFiles(host, localFiles, remoteDir, dryRun));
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
