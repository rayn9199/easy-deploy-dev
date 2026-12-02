package com.easy.deploy.mcp.tool;

import com.easy.deploy.core.deploy.bean.EasyBackupFile;
import com.easy.deploy.core.deploy.bean.EasyBackupTask;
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
            description = "查询所有部署备份记录（备份任务ID、时间、目标服务器、备份文件清单）。rollback 工具使用此处返回的 taskId 进行回滚。密码等敏感信息不会返回。")
    public Map<String, Object> listBackups() {
        return auditService.audited("list_backups", Collections.emptyMap(), this::doListBackups);
    }

    @Tool(name = "rollback",
            description = "按备份任务ID回滚：把该次部署时自动备份的远程文件恢复到原位置（SSH执行 cp -p 覆盖回写）。回滚前请先用 list_backups 确认 taskId 对应的文件清单。")
    public Map<String, Object> rollback(
            @ToolParam(required = true, description = "备份任务ID：list_backups 返回的 taskId") String backupTaskId) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("backupTaskId", backupTaskId);
        return auditService.audited("rollback", params, () -> doRollback(backupTaskId));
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

    private Map<String, Object> doRollback(String backupTaskId) {
        if (backupTaskId == null || backupTaskId.isBlank()) {
            throw new EasyMcpException("backupTaskId 参数不能为空，请先调用 list_backups 查看可用备份");
        }
        EasyBackupManager.RestoreResult restoreResult = backupManager.restore(backupTaskId.trim());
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
