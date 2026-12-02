package com.easy.deploy.core.deploy.sync;

/**
 * 同步部署单文件结果项
 */
public class EasySyncDeployFileItem {

    private final String localFile;
    private String remotePath;
    private Long size;
    private boolean precheckOk = true;
    private String error;
    private String backedUpTo;
    private Boolean uploaded;
    private Long remoteSize;

    public EasySyncDeployFileItem(String localFile) {
        this.localFile = localFile;
    }

    public String getLocalFile() {
        return localFile;
    }

    public String getRemotePath() {
        return remotePath;
    }

    public void setRemotePath(String remotePath) {
        this.remotePath = remotePath;
    }

    public Long getSize() {
        return size;
    }

    public void setSize(Long size) {
        this.size = size;
    }

    public boolean isPrecheckOk() {
        return precheckOk;
    }

    public void setPrecheckOk(boolean precheckOk) {
        this.precheckOk = precheckOk;
    }

    public String getError() {
        return error;
    }

    public void setError(String error) {
        this.error = error;
    }

    public String getBackedUpTo() {
        return backedUpTo;
    }

    public void setBackedUpTo(String backedUpTo) {
        this.backedUpTo = backedUpTo;
    }

    public Boolean getUploaded() {
        return uploaded;
    }

    public void setUploaded(Boolean uploaded) {
        this.uploaded = uploaded;
    }

    public Long getRemoteSize() {
        return remoteSize;
    }

    public void setRemoteSize(Long remoteSize) {
        this.remoteSize = remoteSize;
    }
}
