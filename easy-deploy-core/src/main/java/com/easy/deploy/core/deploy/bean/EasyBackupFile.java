package com.easy.deploy.core.deploy.bean;

public class EasyBackupFile {
    private String sourcePath;
    private String backupPath;

    private String backupTime;

    public EasyBackupFile(String sourcePath, String backupPath) {
        this.sourcePath = sourcePath;
        this.backupPath = backupPath;
    }

    public EasyBackupFile() {}

    public String getSourcePath() {
        return sourcePath;
    }

    public void setSourcePath(String sourcePath) {
        this.sourcePath = sourcePath;
    }

    public String getBackupPath() {
        return backupPath;
    }

    public void setBackupPath(String backupPath) {
        this.backupPath = backupPath;
    }

    public String getBackupTime() {
        return backupTime;
    }

    public void setBackupTime(String backupTime) {
        this.backupTime = backupTime;
    }

    @Override
    public String toString() {
        return "EasyBackupFile{" +
                "sourcePath='" + sourcePath + '\'' +
                ", backupPath='" + backupPath + '\'' +
                ", backupTime='" + backupTime + '\'' +
                '}';
    }
}
