package com.easy.deploy.core.deploy.sync;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 同步部署结果
 * 提供结构化访问（供桌面端等Java调用方）与 toMap（供MCP等JSON序列化场景）
 */
public class EasySyncDeployResult {

    private boolean success;
    private boolean dryRun;
    private String host;
    private String hostDisplayName;
    private String remoteDir;
    private String backupTaskId;
    private String backupDir;
    private String message;
    private final List<EasySyncDeployFileItem> files = new ArrayList<>();

    public Map<String, Object> toMap() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", success);
        result.put("dryRun", dryRun);
        result.put("host", host);
        result.put("hostDisplayName", hostDisplayName);
        result.put("remoteDir", remoteDir);
        if (backupTaskId != null) {
            result.put("backupTaskId", backupTaskId);
        }
        if (backupDir != null) {
            result.put("backupDir", backupDir);
        }
        result.put("message", message);

        List<Map<String, Object>> fileMaps = new ArrayList<>();
        for (EasySyncDeployFileItem item : files) {
            Map<String, Object> fileMap = new LinkedHashMap<>();
            fileMap.put("localFile", item.getLocalFile());
            fileMap.put("remotePath", item.getRemotePath());
            fileMap.put("size", item.getSize());
            fileMap.put("precheckOk", item.isPrecheckOk());
            if (item.getError() != null) {
                fileMap.put("error", item.getError());
            }
            if (item.getBackedUpTo() != null) {
                fileMap.put("backedUpTo", item.getBackedUpTo());
            }
            if (item.getUploaded() != null) {
                fileMap.put("uploaded", item.getUploaded());
            }
            if (item.getRemoteSize() != null) {
                fileMap.put("remoteSize", item.getRemoteSize());
            }
            fileMaps.add(fileMap);
        }
        result.put("files", fileMaps);
        return result;
    }

    public boolean isSuccess() {
        return success;
    }

    public void setSuccess(boolean success) {
        this.success = success;
    }

    public boolean isDryRun() {
        return dryRun;
    }

    public void setDryRun(boolean dryRun) {
        this.dryRun = dryRun;
    }

    public String getHost() {
        return host;
    }

    public void setHost(String host) {
        this.host = host;
    }

    public String getHostDisplayName() {
        return hostDisplayName;
    }

    public void setHostDisplayName(String hostDisplayName) {
        this.hostDisplayName = hostDisplayName;
    }

    public String getRemoteDir() {
        return remoteDir;
    }

    public void setRemoteDir(String remoteDir) {
        this.remoteDir = remoteDir;
    }

    public String getBackupTaskId() {
        return backupTaskId;
    }

    public void setBackupTaskId(String backupTaskId) {
        this.backupTaskId = backupTaskId;
    }

    public String getBackupDir() {
        return backupDir;
    }

    public void setBackupDir(String backupDir) {
        this.backupDir = backupDir;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public List<EasySyncDeployFileItem> getFiles() {
        return files;
    }
}
