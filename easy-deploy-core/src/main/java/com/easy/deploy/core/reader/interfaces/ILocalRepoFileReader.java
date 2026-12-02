package com.easy.deploy.core.reader.interfaces;

import com.easy.deploy.core.reader.beans.CommitLogFile;

import java.util.List;

/**
 * 读取本地修改文件
 */
public interface ILocalRepoFileReader {
    List<CommitLogFile> read();
}
