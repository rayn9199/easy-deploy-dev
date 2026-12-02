package com.easy.deploy.core.reader.beans;

import com.easy.deploy.core.reader.constant.EasyCommitActionEnum;

import java.util.Date;
import java.util.List;
import java.util.Set;

public class CommitLogEntity {
    /**
     * 提交记录标识
     */
    private String commitId;

    /**
     * 本次版本的变化，如修改、新增、删除等
     */
    private Set<EasyCommitActionEnum> actions;

    /**
     * 提交用户
     */
    private String author;

    /**
     * 版本
     */
    private String comment;

    /**
     * 提交时间
     */
    private Date date;

    /**
     * 文件列表
     */
    private List<CommitLogFile> logFileList;

    public CommitLogEntity() {

    }

    public CommitLogEntity(String commitId, Set<EasyCommitActionEnum> actions, String author, String comment, Date date, List<CommitLogFile> logFileList) {
        this.commitId = commitId;
        this.actions = actions;
        this.author = author;
        this.comment = comment;
        this.date = date;
        this.logFileList = logFileList;
    }


    public String getCommitId() {
        return commitId;
    }

    public void setCommitId(String commitId) {
        this.commitId = commitId;
    }

    public Set<EasyCommitActionEnum> getActions() {
        return actions;
    }

    public void setActions(Set<EasyCommitActionEnum> actions) {
        this.actions = actions;
    }

    public String getAuthor() {
        return author;
    }

    public void setAuthor(String author) {
        this.author = author;
    }

    public String getComment() {
        return comment;
    }

    public void setComment(String comment) {
        this.comment = comment;
    }

    public Date getDate() {
        return date;
    }

    public void setDate(Date date) {
        this.date = date;
    }

    public List<CommitLogFile> getLogFileList() {
        return logFileList;
    }

    public void setLogFileList(List<CommitLogFile> logFileList) {
        this.logFileList = logFileList;
    }

    @Override
    public String toString() {
        return "CommitLogEntity{" +
                "commitId='" + commitId + '\'' +
                ", actions=" + actions +
                ", author='" + author + '\'' +
                ", comment='" + comment + '\'' +
                ", date=" + date +
                ", logFileList=" + logFileList +
                '}';
    }


}
