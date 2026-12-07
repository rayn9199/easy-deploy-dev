package com.easy.deploy.core.deploy.bean;

public class EasyBackupFile {
    private String sourcePath;
    private String backupPath;

    private String backupTime;

    /** 备份时远端本不存在的文件（回滚时应删除而非还原） */
    private boolean isNew;

    public EasyBackupFile(String sourcePath, String backupPath) {
        this.sourcePath = sourcePath;
        this.backupPath = backupPath;
    }

    public EasyBackupFile() {}

    public boolean isNew() {
        return isNew;
    }

    public void setNew(boolean isNew) {
        this.isNew = isNew;
    }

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
