package com.easy.deploy.core.deploy.incremental;

import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.core.deploy.bean.EasyDeployFile;

import java.util.ArrayList;
import java.util.List;

/**
 * 增量同步变更检测结果
 * 将待发布文件分为三类：新增、变更、跳过（远程已是最新）
 */
public class EasyChangeSummary {

    /**
     * 远程不存在，需要新增上传的文件
     */
    private final List<EasyDeployFile> addedFiles = new ArrayList<>();

    /**
     * 远程已存在但内容有变化，需要覆盖上传的文件
     */
    private final List<EasyDeployFile> changedFiles = new ArrayList<>();

    /**
     * 与远程一致，跳过上传的文件
     */
    private final List<EasyDeployFile> skippedFiles = new ArrayList<>();

    public List<EasyDeployFile> getAddedFiles() {
        return addedFiles;
    }

    public List<EasyDeployFile> getChangedFiles() {
        return changedFiles;
    }

    public List<EasyDeployFile> getSkippedFiles() {
        return skippedFiles;
    }

    /**
     * 实际需要上传的文件（新增+变更）
     */
    public List<EasyDeployFile> filesToUpload() {
        List<EasyDeployFile> result = new ArrayList<>(addedFiles);
        result.addAll(changedFiles);
        return result;
    }

    public int totalCount() {
        return addedFiles.size() + changedFiles.size() + skippedFiles.size();
    }

    /**
     * 增量摘要文案，如：共 120 个文件：新增 3、变更 5、跳过 112
     */
    public String summaryText() {
        return Messages.get("sync.summary",
                totalCount(), addedFiles.size(), changedFiles.size(), skippedFiles.size());
    }
}
