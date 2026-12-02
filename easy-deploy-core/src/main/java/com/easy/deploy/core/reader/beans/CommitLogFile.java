package com.easy.deploy.core.reader.beans;

import com.easy.deploy.core.deploy.bean.EasyDeployFile;
import com.easy.deploy.core.reader.constant.EasyCommitActionEnum;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;

import java.util.List;
import java.util.Objects;

/**
 * 提交记录文件对象
 */
public class CommitLogFile {

    /**
     * svn文件路径
     */
    private String repoAbsPath;

    /**
     * 本地文件路径
     */
    private String localAbsPath;

    private String localRelPath;

    /**
     * 文件后缀
     */
    private String extension;

    /**
     * 最后修改时间
     */
    private long lastModifyTime;

    /**
     * 是否已编译
     */
    private final BooleanProperty compiled = new SimpleBooleanProperty();

    /**
     * 文件发布信息
     */
    List<EasyDeployFile> easyDeployFileList;

    /**
     * 操作类型：新增、修改、删除等
     */
    private EasyCommitActionEnum action;

    public String getRepoAbsPath() {
        return repoAbsPath;
    }

    public void setRepoAbsPath(String repoAbsPath) {
        this.repoAbsPath = repoAbsPath;
    }

    public String getLocalAbsPath() {
        return localAbsPath;
    }

    public void setLocalAbsPath(String localAbsPath) {
        this.localAbsPath = localAbsPath;
    }

    public String getLocalRelPath() {
        return localRelPath;
    }

    public void setLocalRelPath(String localRelPath) {
        this.localRelPath = localRelPath;
    }

    public String getExtension() {
        return extension;
    }

    public void setExtension(String extension) {
        this.extension = extension;
    }

    public long getLastModifyTime() {
        return lastModifyTime;
    }

    public void setLastModifyTime(long lastModifyTime) {
        this.lastModifyTime = lastModifyTime;
    }

    public EasyCommitActionEnum getAction() {
        return action;
    }

    public void setAction(EasyCommitActionEnum action) {
        this.action = action;
    }

    public BooleanProperty compiledProperty() {
        return compiled;
    }

    public boolean isCompiled() {
        return compiled.get();
    }

    public void setCompiled(boolean compiled) {
        this.compiled.set(compiled);
    }

    public List<EasyDeployFile> getEasyDeployFileList() {
        return easyDeployFileList;
    }

    public void setEasyDeployFileList(List<EasyDeployFile> easyDeployFileList) {
        this.easyDeployFileList = easyDeployFileList;
    }

    @Override
    public String toString() {
        return "CommitLogFile{" +
                "svnAbsPath='" + repoAbsPath + '\'' +
                ", localAbsPath='" + localAbsPath + '\'' +
                ", localRelPath='" + localRelPath + '\'' +
                ", extension='" + extension + '\'' +
                ", lastModifyTime=" + lastModifyTime +
                ", compiled=" + compiled +
                ", easyDeployFileList=" + easyDeployFileList +
                ", action=" + action +
                '}';
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        CommitLogFile logFile = (CommitLogFile) o;
        return repoAbsPath.equals(logFile.repoAbsPath) && localAbsPath.equals(logFile.localAbsPath) && extension.equals(logFile.extension);
    }

    @Override
    public int hashCode() {
        return Objects.hash(repoAbsPath, localAbsPath, extension);
    }
}
