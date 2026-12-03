package com.easy.deploy.core.repo;

import com.easy.deploy.core.i18n.Messages;

import com.easy.deploy.core.reader.constant.EasyRepoConstant;
import com.easy.deploy.core.repo.bean.LocalRepoInfo;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;

public class GitLocalRepositoryReader implements ILocalRepositoryReader{

    private static final Logger log = LoggerFactory.getLogger(GitLocalRepositoryReader.class);

    @Override
    public LocalRepoInfo read(String localDir) {
        LocalRepoInfo repoInfo = new LocalRepoInfo();
        // 1. 打开本地 Git 仓库
        File repoDir = new File(localDir, ".git");
        try (Repository repository = new FileRepositoryBuilder()
                .setGitDir(repoDir)
                .build()) {
            String name = repository.getWorkTree().getName();
            repoInfo.setRepoName(name);
            repoInfo.setBranchName(repository.getBranch());
            repoInfo.setType(EasyRepoConstant.REPO_TYPE_GIT);
        } catch (IOException e) {
            log.error(Messages.log("core.git.log.localInfoFailed"), e);
        }
        return repoInfo;
    }
}
