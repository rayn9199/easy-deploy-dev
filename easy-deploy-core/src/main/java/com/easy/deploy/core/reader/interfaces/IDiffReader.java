package com.easy.deploy.core.reader.interfaces;

import com.easy.deploy.core.reader.beans.CommitLogFile;
import com.easy.deploy.core.reader.beans.DiffContent;

/**
 * 代码差异读取接口
 *
 * 支持Git和SVN两种版本控制系统的代码对比功能
 */
public interface IDiffReader {

    /**
     * 获取未提交文件的差异内容
     * 对比工作区文件与仓库中最新版本的差异
     *
     * @param commitLogFile 要对比的文件
     * @return 差异内容（unified diff格式）
     */
    String getUncommittedDiff(CommitLogFile commitLogFile);

    /**
     * 获取已提交文件的差异内容
     * 对比指定提交版本与其父版本的差异
     *
     * @param commitLogFile 要对比的文件
     * @param commitId 提交ID（Git为commit hash，SVN为revision number）
     * @return 差异内容（unified diff格式）
     */
    String getCommittedDiff(CommitLogFile commitLogFile, String commitId);

    /**
     * 获取未提交文件的两个版本内容（用于左右对比显示）
     * 左边为仓库中最新版本，右边为工作区版本
     *
     * @param commitLogFile 要对比的文件
     * @return 包含旧版本和新版本内容的DiffContent对象
     */
    DiffContent getUncommittedDiffContent(CommitLogFile commitLogFile);

    /**
     * 获取已提交文件的两个版本内容（用于左右对比显示）
     * 左边为提交前版本，右边为提交后版本
     *
     * @param commitLogFile 要对比的文件
     * @param commitId 提交ID
     * @return 包含旧版本和新版本内容的DiffContent对象
     */
    DiffContent getCommittedDiffContent(CommitLogFile commitLogFile, String commitId);
}
