package com.easy.deploy.core.reader.interfaces;

import com.easy.deploy.core.reader.beans.CommitLogEntity;

import java.util.List;

/**
 * 读取版本管理系统提交记录
 */
public interface ICommitLogReader {
    List<CommitLogEntity> read();
}
