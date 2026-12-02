package com.easy.deploy.core.reader.git;

import com.easy.deploy.core.reader.beans.CommitLogFile;
import com.easy.deploy.core.reader.beans.config.RepositoryConfig;
import com.easy.deploy.core.reader.constant.EasyCommitActionEnum;
import com.easy.deploy.core.reader.interfaces.ILocalRepoFileReader;
import com.easy.deploy.core.reader.manager.MultiRepoManager;
import com.easy.deploy.core.reader.util.PathUtils;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.Status;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;

@Component
public class GitLocalRepoFileReader implements ILocalRepoFileReader {

    @Autowired
    private MultiRepoManager multiRepoManager;

    /**
     * 用于工厂方法设置 MultiRepoManager
     */
    public void setMultiRepoManager(MultiRepoManager multiRepoManager) {
        this.multiRepoManager = multiRepoManager;
    }

    @Override
    public List<CommitLogFile> read() {
        List<CommitLogFile> localList = new ArrayList<>();
        RepositoryConfig repositoryConfig = multiRepoManager.getCurrentRepo().getRepositoryConfig();
        // 1. 打开本地 Git 仓库
        File repoDir = new File( repositoryConfig.getLocalRepoRoot() + "\\.git");
        try (Repository repository = new FileRepositoryBuilder()
                .setGitDir(repoDir)
                .build();
             Git git = new Git(repository)) {
            // 获取仓库状态
            Status status = git.status().call();
            status.getUncommittedChanges();
            Set<String> addList = status.getAdded();
            localList.addAll(geneLocalFile(addList, EasyCommitActionEnum.ADD));
            Set<String> changedList = status.getChanged();
            localList.addAll(geneLocalFile(changedList, EasyCommitActionEnum.MODIFY));
            Set<String> removedList = status.getRemoved();
            localList.addAll(geneLocalFile(removedList, EasyCommitActionEnum.DELETE));
            Set<String> missingList = status.getMissing();
            localList.addAll(geneLocalFile(missingList, EasyCommitActionEnum.DELETE));
            Set<String> modifiedList = status.getModified();
            localList.addAll(geneLocalFile(modifiedList, EasyCommitActionEnum.MODIFY));
            Set<String> conflictingList = status.getConflicting();
            localList.addAll(geneLocalFile(conflictingList, EasyCommitActionEnum.CONFLICT));
        } catch (IOException | GitAPIException e) {
            e.printStackTrace();
        }
        return localList;
    }

    private List<CommitLogFile> geneLocalFile(Set<String> pathList, EasyCommitActionEnum action) {
        List<CommitLogFile> fileList = new ArrayList<>();
        String localRepoRoot = multiRepoManager.getCurrentRepo().getRepositoryConfig().getLocalRepoRoot();
        for (String path : pathList) {
            path = path.replaceAll("/", Matcher.quoteReplacement(File.separator));
            String localAbsPath = localRepoRoot + "\\" + path;
            CommitLogFile commitLogFile = new CommitLogFile();
            commitLogFile.setLocalAbsPath(localAbsPath);
            commitLogFile.setLocalRelPath(PathUtils.toRelativePath(localAbsPath, localRepoRoot));
            String extension = localAbsPath.substring(localAbsPath.lastIndexOf(".") + 1);
            commitLogFile.setExtension(extension);
            File localFile = new File(localAbsPath);
            commitLogFile.setLastModifyTime(localFile.lastModified());
            commitLogFile.setRepoAbsPath(localAbsPath);
            commitLogFile.setAction(action);
            fileList.add(commitLogFile);
        }
        return fileList;
    }


}
