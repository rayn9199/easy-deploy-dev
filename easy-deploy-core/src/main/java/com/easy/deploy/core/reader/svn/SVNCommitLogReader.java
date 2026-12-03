package com.easy.deploy.core.reader.svn;

import com.easy.deploy.core.i18n.Messages;

import com.easy.deploy.core.reader.beans.CommitLogEntity;
import com.easy.deploy.core.reader.beans.CommitLogFile;
import com.easy.deploy.core.reader.beans.config.MultiRepositoryConfig;
import com.easy.deploy.core.reader.beans.config.RepositoryConfig;
import com.easy.deploy.core.reader.constant.EasyCommitActionEnum;
import com.easy.deploy.core.reader.interfaces.ICommitLogReader;
import com.easy.deploy.core.reader.manager.MultiRepoManager;
import com.easy.deploy.core.reader.security.RSAUtils;
import com.easy.deploy.core.reader.util.PathUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.tmatesoft.svn.core.SVNLogEntry;
import org.tmatesoft.svn.core.SVNLogEntryPath;
import org.tmatesoft.svn.core.SVNNodeKind;
import org.tmatesoft.svn.core.SVNURL;
import org.tmatesoft.svn.core.internal.wc.DefaultSVNOptions;
import org.tmatesoft.svn.core.wc.*;

import java.io.File;
import java.util.*;
import java.util.regex.Matcher;

public class SVNCommitLogReader implements ICommitLogReader {

    private static final Logger log = LoggerFactory.getLogger(SVNCommitLogReader.class);

    private final MultiRepoManager multiRepoManager;

    private String branchName;

    public SVNCommitLogReader(MultiRepoManager multiRepoManager) {
        this.multiRepoManager = multiRepoManager;
    }

    @Override
    public List<CommitLogEntity> read() {
        return readCommitLogEntity();
    }

    public List<CommitLogEntity> readCommitLogEntity() {
        List<CommitLogEntity> commitLogEntities = new ArrayList<>();
        try {
            List<SVNLogEntry> svnLogEntries = readSVNEntity();
            for (SVNLogEntry svnLogEntry : svnLogEntries) {
                commitLogEntities.add(svnEntityToCommitEntity(svnLogEntry));
            }
        } catch (Exception e) {
            log.error(Messages.log("core.svn.log.readLogFailed"), e);
        }
        return commitLogEntities;
    }

    private List<SVNLogEntry> readSVNEntity() throws Exception {
        List<SVNLogEntry> svnLogEntries = new ArrayList<>();
        MultiRepositoryConfig currentRepo = multiRepoManager.getCurrentRepo();
        if (currentRepo == null) {
            return Collections.emptyList();
        }
        RepositoryConfig repoConfig = currentRepo.getRepositoryConfig();
        DefaultSVNOptions options = SVNWCUtil.createDefaultOptions(true);
        SVNClientManager clientManager = SVNClientManager.newInstance(options, repoConfig.getUsername(), RSAUtils.decrypt(repoConfig.getPassword()));
        SVNURL repositoryURL = null;
        try {
            SVNInfo svnInfo = clientManager.getWCClient().doInfo(new File(repoConfig.getLocalRepoRoot()), null);
            repositoryURL = svnInfo.getURL();
        } catch (Exception e) {
            log.error(Messages.log("core.svn.log.repoInfoFailed"), e);
        }
        if (repositoryURL == null) {
            return Collections.emptyList();
        }
        branchName = genBranchName(repositoryURL);
        SVNLogClient logClient = clientManager.getLogClient();
        try {
            SVNRevision.create(new Date());
            logClient.doLog(repositoryURL, null, null, null, null,
                    false, true, false,
                    0, null, logEntry -> {
                        synchronized (svnLogEntries) {
                            svnLogEntries.add(logEntry);
                        }
                    });
        } catch (Exception e) {
            log.error(Messages.log("core.svn.log.entryFailed"), e);
        }
        return svnLogEntries;
    }

    private CommitLogEntity svnEntityToCommitEntity(SVNLogEntry logEntry) {
        CommitLogEntity entity = new CommitLogEntity();
        entity.setCommitId(String.valueOf(logEntry.getRevision()));
        entity.setAuthor(logEntry.getAuthor());
        entity.setComment(logEntry.getMessage());
        entity.setDate(logEntry.getDate());
        List<CommitLogFile> commitLogFiles = new ArrayList<>();
        Set<EasyCommitActionEnum> entityActions = new HashSet<>();
        Map<String, SVNLogEntryPath> changedPaths = logEntry.getChangedPaths();
        Set<Map.Entry<String, SVNLogEntryPath>> entries = changedPaths.entrySet();
        MultiRepositoryConfig currentRepo = multiRepoManager.getCurrentRepo();
        String localRepoRoot = currentRepo.getRepositoryConfig().getLocalRepoRoot();
        for (Map.Entry<String, SVNLogEntryPath> logPathEntry : entries) {
            SVNLogEntryPath entryPath = logPathEntry.getValue();
            if (entryPath.getKind().equals(SVNNodeKind.DIR)) {
                continue;
            }
            CommitLogFile commitLogFile = new CommitLogFile();
            char type = entryPath.getType();
            String filePath = entryPath.getPath();
            commitLogFile.setRepoAbsPath(filePath);
            String localAbsPath = filePath.replace("/branches/" + branchName, localRepoRoot).replaceAll("/", Matcher.quoteReplacement(File.separator));
            commitLogFile.setLocalAbsPath(localAbsPath);
            String relPath = PathUtils.toRelativePath(localAbsPath, localRepoRoot);
            commitLogFile.setLocalRelPath(relPath);
            File file = new File(localAbsPath);
            if (file.exists()) {
                commitLogFile.setLastModifyTime(file.lastModified());
            }
            int extensionIndex = filePath.lastIndexOf(".");
            if (extensionIndex != -1) {
                String extension = filePath.substring(extensionIndex + 1);
                commitLogFile.setExtension(extension);
            }
            if (type == SVNLogEntryPath.TYPE_ADDED) {
                commitLogFile.setAction(EasyCommitActionEnum.ADD);
            } else if (type == SVNLogEntryPath.TYPE_DELETED) {
                commitLogFile.setAction(EasyCommitActionEnum.DELETE);
            } else if (type == SVNLogEntryPath.TYPE_REPLACED) {
                commitLogFile.setAction(EasyCommitActionEnum.REPLACE);
            } else {
                commitLogFile.setAction(EasyCommitActionEnum.MODIFY);
            }
            entityActions.add(commitLogFile.getAction());
            commitLogFiles.add(commitLogFile);
        }
        entity.setLogFileList(commitLogFiles);
        entity.setActions(entityActions);
        return entity;
    }

    private String genBranchName(SVNURL repositoryURL) {
        // 提取分支名称
        String[] pathSegments = repositoryURL.getPath().split("/");

        String branchName = null;
        for (int i = 0; i < pathSegments.length; i++) {
            if ("branches".equals(pathSegments[i]) && i + 1 < pathSegments.length) {
                branchName = pathSegments[i + 1];
                break;
            }
        }
        return branchName;
    }

}
