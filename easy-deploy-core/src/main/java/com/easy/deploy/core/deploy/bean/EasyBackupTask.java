package com.easy.deploy.core.deploy.bean;

import com.easy.deploy.core.reader.beans.config.HostServerConfig;

import java.util.List;

public class EasyBackupTask {
    private String taskId;
    private String backupTime;

    private HostServerConfig hostInfo;
    private List<EasyBackupFile> backupFileList;

    public String getTaskId() {
        return taskId;
    }

    public void setTaskId(String taskId) {
        this.taskId = taskId;
    }

    public String getBackupTime() {
        return backupTime;
    }

    public void setBackupTime(String backupTime) {
        this.backupTime = backupTime;
    }

    public HostServerConfig getHostInfo() {
        return hostInfo;
    }

    public void setHostInfo(HostServerConfig hostInfo) {
        this.hostInfo = hostInfo;
    }

    public List<EasyBackupFile> getBackupFileList() {
        return backupFileList;
    }

    public void setBackupFileList(List<EasyBackupFile> backupFileList) {
        this.backupFileList = backupFileList;
    }

    @Override
    public String toString() {
        return "EasyBackupTask{" +
                "taskId='" + taskId + '\'' +
                ", backupTime='" + backupTime + '\'' +
                ", hostInfo=" + hostInfo +
                ", backupFileList=" + backupFileList +
                '}';
    }
}
