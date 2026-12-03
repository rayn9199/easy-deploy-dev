package com.easy.deploy.core.reader.git;

import com.easy.deploy.core.i18n.Messages;

import com.easy.deploy.core.reader.beans.CommitLogEntity;
import com.easy.deploy.core.reader.beans.CommitLogFile;
import com.easy.deploy.core.reader.beans.config.MultiRepositoryConfig;
import com.easy.deploy.core.reader.beans.config.RepositoryConfig;
import com.easy.deploy.core.reader.constant.EasyCommitActionEnum;
import com.easy.deploy.core.reader.interfaces.ICommitLogReader;
import com.easy.deploy.core.reader.manager.MultiRepoManager;
import com.easy.deploy.core.reader.util.PathUtils;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.diff.DiffEntry;
import org.eclipse.jgit.diff.DiffFormatter;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.eclipse.jgit.util.io.DisabledOutputStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Component
public class GitCommitLogReader implements ICommitLogReader {

    private static final Logger log = LoggerFactory.getLogger(GitCommitLogReader.class);

    @Autowired
    private MultiRepoManager multiRepoManager;

    /**
     * 用于工厂方法设置 MultiRepoManager
     */
    public void setMultiRepoManager(MultiRepoManager multiRepoManager) {
        this.multiRepoManager = multiRepoManager;
    }

    @Override
    public List<CommitLogEntity> read() {
        return readGitEntity();
    }

    public List<CommitLogEntity> readGitEntity() {
        List<CommitLogEntity> entityList = new ArrayList<>();
        RepositoryConfig repositoryConfig = multiRepoManager.getCurrentRepo().getRepositoryConfig();
        // 1. 打开本地 Git 仓库
        File repoDir = new File(repositoryConfig.getLocalRepoRoot(), ".git");
        try (Repository repository = new FileRepositoryBuilder()
                .setGitDir(repoDir)
                .build();
             Git git = new Git(repository)) {
                // 2. 查询所有提交日志（按时间倒序）
                Iterable<RevCommit> logs = git.log().call();

                // 3. 遍历提交记录
                for (RevCommit commit : logs) {
                    CommitLogEntity commitLogEntity = new CommitLogEntity();
                    List<CommitLogFile> commitLogFileList = printDetailedChanges(git, commit);
                    Set<EasyCommitActionEnum> actionSet = commitLogFileList.stream().map(CommitLogFile::getAction).collect(Collectors.toSet());
                    commitLogEntity.setLogFileList(commitLogFileList);
                    commitLogEntity.setActions(actionSet);
                    commitLogEntity.setCommitId(commit.getName());
                    commitLogEntity.setComment(commit.getShortMessage());
                    PersonIdent authorInfo = commit.getAuthorIdent();
                    commitLogEntity.setAuthor(authorInfo.getName());
                    commitLogEntity.setDate(Date.from(authorInfo.getWhenAsInstant()));
                    entityList.add(commitLogEntity);
                }
            } catch (IOException | GitAPIException e) {
                log.error(Messages.log("core.git.log.readLogFailed"), e);
            }
        return entityList;
    }

    private List<CommitLogFile> printDetailedChanges(Git git, RevCommit commit) throws IOException, GitAPIException {
        MultiRepositoryConfig currentRepo = multiRepoManager.getCurrentRepo();
        String localRepoRoot = currentRepo.getRepositoryConfig().getLocalRepoRoot();
        List<CommitLogFile> commitLogFileList = new ArrayList<>();
        if (commit.getParentCount() == 0) {
            try (TreeWalk treeWalk = new TreeWalk(git.getRepository())) {
                treeWalk.addTree(commit.getTree());
                treeWalk.setRecursive(true);
                while (treeWalk.next()) {
                    String pathString = treeWalk.getPathString();
                    EasyCommitActionEnum actionType = EasyCommitActionEnum.ADD;
                    CommitLogFile commitLogFile = new CommitLogFile();
                    // 使用 PathUtils 统一处理路径（优化：消除硬编码分隔符）
                    String localAbsPath = PathUtils.toLocalPath(localRepoRoot, pathString);
                    commitLogFile.setLocalAbsPath(localAbsPath);
                    commitLogFile.setLocalRelPath(PathUtils.toRelativePath(localAbsPath, localRepoRoot));
                    commitLogFile.setExtension(PathUtils.getExtension(localAbsPath));
                    File localFile = new File(localAbsPath);
                    commitLogFile.setLastModifyTime(localFile.lastModified());
                    commitLogFile.setRepoAbsPath(pathString);
                    commitLogFile.setAction(actionType);
                    commitLogFileList.add(commitLogFile);
                }
            }
            return commitLogFileList;
        }

        RevCommit parent = commit.getParent(0);
        try (RevWalk revWalk = new RevWalk(git.getRepository())) {
            DiffFormatter diffFormatter = new DiffFormatter(DisabledOutputStream.INSTANCE);
            diffFormatter.setRepository(git.getRepository());

            for (DiffEntry entry : diffFormatter.scan(parent.getTree(), commit.getTree())) {
                String pathString = "";
                EasyCommitActionEnum actionType = null;
                switch (entry.getChangeType()) {
                    case ADD:
                        pathString = entry.getNewPath();
                        actionType = EasyCommitActionEnum.ADD;
                        break;
                    case DELETE:
                        pathString = entry.getOldPath();
                        actionType = EasyCommitActionEnum.DELETE;
                        break;
                    case MODIFY:
                        pathString = entry.getNewPath();
                        actionType = EasyCommitActionEnum.MODIFY;
                        break;
                    case RENAME:
                        pathString = entry.getNewPath();
                        actionType = EasyCommitActionEnum.REPLACE;
                        break;
                    case COPY:
                        pathString = entry.getNewPath();
                        actionType = EasyCommitActionEnum.ADD;
                        break;
                    default:
                        pathString = entry.getNewPath();
                        actionType = EasyCommitActionEnum.MODIFY;
                }
                CommitLogFile commitLogFile = new CommitLogFile();
                // 使用 PathUtils 统一处理路径（优化：消除硬编码分隔符）
                String localAbsPath = PathUtils.toLocalPath(localRepoRoot, pathString);
                commitLogFile.setLocalAbsPath(localAbsPath);
                commitLogFile.setLocalRelPath(PathUtils.toRelativePath(localAbsPath, localRepoRoot));
                commitLogFile.setExtension(PathUtils.getExtension(localAbsPath));
                File localFile = new File(localAbsPath);
                commitLogFile.setLastModifyTime(localFile.lastModified());
                commitLogFile.setRepoAbsPath(pathString);
                commitLogFile.setAction(actionType);
                commitLogFileList.add(commitLogFile);
            }
        }
        return commitLogFileList;
    }

}
