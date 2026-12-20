package com.easy.deploy.mcp.tool;

import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.core.deploy.bean.EasyBackupFile;
import com.easy.deploy.core.deploy.bean.EasyBackupTask;
import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.easy.deploy.core.deploy.manager.backup.EasyBackupManager;
import com.easy.deploy.mcp.audit.EasyMcpAuditService;
import com.easy.deploy.mcp.support.EasyMcpException;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 备份查询与回滚工具
 * 复用 core 的 EasyBackupManager：与桌面端共用 easy_backup_task / easy_backup_file_list 账本
 */
@Component
public class EasyBackupTool {

    private static final DateTimeFormatter TIME_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final EasyBackupManager backupManager;
    private final EasyMcpAuditService auditService;

    public EasyBackupTool(EasyBackupManager backupManager, EasyMcpAuditService auditService) {
        this.backupManager = backupManager;
        this.auditService = auditService;
    }

    @Tool(name = "list_backups",
            description = "mcp.tool.listBackups.description")
    public Map<String, Object> listBackups() {
        return auditService.audited("list_backups", Collections.emptyMap(), this::doListBackups);
    }

    @Tool(name = "rollback",
            description = "mcp.tool.rollback.description")
    public Map<String, Object> rollback(
            @ToolParam(required = true, description = "mcp.tool.rollback.param.backupTaskId") String backupTaskId,
            @ToolParam(required = false, description = "mcp.tool.rollback.param.files") List<String> files) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("backupTaskId", backupTaskId);
        params.put("files", files);
        return auditService.audited("rollback", params, () -> doRollback(backupTaskId, files));
    }

    /** Internal ledger for filtering by authorized endpoint and deployment root. */
    public List<EasyBackupTask> tasks() {
        return backupManager.queryAllTaskInfo();
    }

    public String createScopedTask(HostServerConfig host) {
        return backupManager.createBackupTask(host.getIp(), host.getPort(), host.getUsername());
    }

    public void recordScopedCopy(String id, String source, String copy) {
        backupManager.recordBackupFile(id, source, copy, false);
    }

    public EasyBackupManager.RestoreResult rollbackScoped(HostServerConfig host, List<EasyBackupFile> files) {
        return backupManager.fileRestore(host, files, null, true);
    }

    private Map<String, Object> doListBackups() {
        List<EasyBackupTask> tasks = backupManager.queryAllTaskInfo();
        List<Map<String, Object>> taskList = new ArrayList<>();
        for (EasyBackupTask task : tasks) {
            Map<String, Object> taskNode = new LinkedHashMap<>();
            taskNode.put("taskId", task.getTaskId());
            taskNode.put("backupTime", formatEpochMillis(task.getBackupTime()));
            // 主机信息脱敏：只保留定位信息，不输出密码
            Map<String, Object> hostNode = new LinkedHashMap<>();
            if (task.getHostInfo() != null) {
                hostNode.put("displayName", nullToNullString(task.getHostInfo().getDisplayName()));
                hostNode.put("ip", nullToNullString(task.getHostInfo().getIp()));
                hostNode.put("port", nullToNullString(task.getHostInfo().getPort()));
                hostNode.put("username", nullToNullString(task.getHostInfo().getUsername()));
            }
            taskNode.put("host", hostNode);
            List<Map<String, Object>> fileList = new ArrayList<>();
            if (task.getBackupFileList() != null) {
                for (EasyBackupFile file : task.getBackupFileList()) {
                    Map<String, Object> fileNode = new LinkedHashMap<>();
                    fileNode.put("sourcePath", file.getSourcePath());
                    fileNode.put("backupPath", file.getBackupPath());
                    fileNode.put("backupTime", formatEpochMillis(file.getBackupTime()));
                    fileNode.put("isNew", file.isNew());
                    fileList.add(fileNode);
                }
            }
            taskNode.put("fileCount", fileList.size());
            taskNode.put("files", fileList);
            taskList.add(taskNode);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("total", taskList.size());
        result.put("backups", taskList);
        return result;
    }

    private Map<String, Object> doRollback(String backupTaskId, List<String> files) {
        if (backupTaskId == null || backupTaskId.isBlank()) {
            throw new EasyMcpException(Messages.get("mcp.backup.taskIdRequired"));
        }
        EasyBackupManager.RestoreResult restoreResult = backupManager.restore(backupTaskId.trim(), files);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", restoreResult.isSuccess());
        result.put("backupTaskId", backupTaskId.trim());
        result.put("message", restoreResult.getMessage());
        result.put("restoredFiles", restoreResult.getSuccessFiles());
        result.put("failedFiles", restoreResult.getFailedFiles());
        return result;
    }

    /**
     * core 的备份时间戳是 epoch millis 字符串，转为可读时间；非法值原样返回
     */
    private String formatEpochMillis(String epochMillis) {
        if (epochMillis == null || "null".equals(epochMillis)) {
            return null;
        }
        try {
            return TIME_FORMAT.format(Instant.ofEpochMilli(Long.parseLong(epochMillis))
                    .atZone(ZoneId.systemDefault()));
        } catch (NumberFormatException e) {
            return epochMillis;
        }
    }

    /**
     * core 查询用 String.valueOf 可能产生 "null" 字符串，这里清洗为真正的 null
     */
    private String nullToNullString(String value) {
        return "null".equals(value) ? null : value;
    }
}
