package com.easy.deploy.core.reader.factory;

import com.easy.deploy.core.reader.constant.EasyRepoConstant;
import com.easy.deploy.core.reader.git.GitCommitLogReader;
import com.easy.deploy.core.reader.git.GitDiffReader;
import com.easy.deploy.core.reader.git.GitLocalRepoFileReader;
import com.easy.deploy.core.reader.interfaces.ICommitLogReader;
import com.easy.deploy.core.reader.interfaces.IDiffReader;
import com.easy.deploy.core.reader.interfaces.ILocalRepoFileReader;
import com.easy.deploy.core.reader.manager.MultiRepoManager;
import com.easy.deploy.core.reader.svn.SVNCommitLogReader;
import com.easy.deploy.core.reader.svn.SVNDiffReader;
import com.easy.deploy.core.reader.svn.SVNLocalRepoFileReader;
import com.easy.deploy.core.repo.GitLocalRepositoryReader;
import com.easy.deploy.core.repo.ILocalRepositoryReader;
import com.easy.deploy.core.repo.SVNLocalRepositoryReader;
import com.easy.deploy.util.SpringContextUtil;

public class EasyRepoReaderFactory {

    /**
     * 已提交记录 Reader
     */
    public static ICommitLogReader getCommitLogReader() {
        MultiRepoManager multiRepoManager = SpringContextUtil.getBean(MultiRepoManager.class);
        String type = multiRepoManager.getCurrentRepo().getType();
        if (EasyRepoConstant.REPO_TYPE_GIT.equals(type)) {
            GitCommitLogReader reader = SpringContextUtil.getBean(GitCommitLogReader.class);
            reader.setMultiRepoManager(multiRepoManager);
            return reader;
        } else {
            return new SVNCommitLogReader(multiRepoManager);
        }
    }

    /**
     * 未提交记录 Reader
     */
    public static ILocalRepoFileReader getLocalRepoFileReader() {
        MultiRepoManager multiRepoManager = SpringContextUtil.getBean(MultiRepoManager.class);
        String type = multiRepoManager.getCurrentRepo().getType();
        if (EasyRepoConstant.REPO_TYPE_GIT.equals(type)) {
            GitLocalRepoFileReader reader = SpringContextUtil.getBean(GitLocalRepoFileReader.class);
            reader.setMultiRepoManager(multiRepoManager);
            return reader;
        } else {
            return new SVNLocalRepoFileReader(multiRepoManager);
        }
    }

    /**
     * 本地仓库信息
     */
    public static ILocalRepositoryReader getLocalRepositoryInfoReader(String repoType) {
        if (EasyRepoConstant.REPO_TYPE_GIT.equals(repoType)) {
            return new GitLocalRepositoryReader();
        } else {
            return new SVNLocalRepositoryReader();
        }
    }

    /**
     * 代码差异 Reader
     */
    public static IDiffReader getDiffReader() {
        MultiRepoManager multiRepoManager = SpringContextUtil.getBean(MultiRepoManager.class);
        String type = multiRepoManager.getCurrentRepo().getType();
        if (EasyRepoConstant.REPO_TYPE_GIT.equals(type)) {
            GitDiffReader reader = SpringContextUtil.getBean(GitDiffReader.class);
            reader.setMultiRepoManager(multiRepoManager);
            return reader;
        } else {
            return new SVNDiffReader(multiRepoManager);
        }
    }
}
