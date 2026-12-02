package com.easy.deploy.core.deploy.bean;

import com.easy.deploy.core.reader.constant.EasyCommitActionEnum;

public class EasyDeployFile {
    private String localBinaryFileAbsPath;

    private String remoteFilePath;

    private boolean binaryExists;

    private long localBinaryLastModifyTime;

    EasyCommitActionEnum action;

    public String getLocalBinaryFileAbsPath() {
        return localBinaryFileAbsPath;
    }

    public void setLocalBinaryFileAbsPath(String localBinaryFileAbsPath) {
        this.localBinaryFileAbsPath = localBinaryFileAbsPath;
    }

    public String getRemoteFilePath() {
        return remoteFilePath;
    }

    public void setRemoteFilePath(String remoteFilePath) {
        this.remoteFilePath = remoteFilePath;
    }

    public boolean isBinaryExists() {
        return binaryExists;
    }

    public void setBinaryExists(boolean binaryExists) {
        this.binaryExists = binaryExists;
    }

    public long getLocalBinaryLastModifyTime() {
        return localBinaryLastModifyTime;
    }

    public void setLocalBinaryLastModifyTime(long localBinaryLastModifyTime) {
        this.localBinaryLastModifyTime = localBinaryLastModifyTime;
    }

    public EasyCommitActionEnum getAction() {
        return action;
    }

    public void setAction(EasyCommitActionEnum action) {
        this.action = action;
    }
}
