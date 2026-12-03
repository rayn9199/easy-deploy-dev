package com.easy.deploy.core.reader.svn;

import com.easy.deploy.core.i18n.Messages;

import com.easy.deploy.core.reader.beans.CommitLogFile;
import com.easy.deploy.core.reader.beans.config.MultiRepositoryConfig;
import com.easy.deploy.core.reader.constant.EasyCommitActionEnum;
import com.easy.deploy.core.reader.interfaces.ILocalRepoFileReader;
import com.easy.deploy.core.reader.manager.MultiRepoManager;
import com.easy.deploy.core.reader.util.PathUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.tmatesoft.svn.core.SVNDepth;
import org.tmatesoft.svn.core.SVNException;
import org.tmatesoft.svn.core.SVNNodeKind;
import org.tmatesoft.svn.core.wc.SVNClientManager;
import org.tmatesoft.svn.core.wc.SVNRevision;
import org.tmatesoft.svn.core.wc.SVNStatusClient;
import org.tmatesoft.svn.core.wc.SVNStatusType;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class SVNLocalRepoFileReader implements ILocalRepoFileReader {

    private static final Logger log = LoggerFactory.getLogger(SVNLocalRepoFileReader.class);

    private final MultiRepoManager multiRepoManager;

    public SVNLocalRepoFileReader(MultiRepoManager multiRepoManager) {
        this.multiRepoManager = multiRepoManager;
    }

    @Override
    public List<CommitLogFile> read() {
        List<CommitLogFile> list = new ArrayList<>();
        SVNClientManager clientManager = SVNClientManager.newInstance();
        SVNStatusClient statusClient = clientManager.getStatusClient();
        try {
            MultiRepositoryConfig currentRepo = multiRepoManager.getCurrentRepo();
            if (currentRepo == null) {
                return Collections.emptyList();
            }
            String localRepoRoot = currentRepo.getRepositoryConfig().getLocalRepoRoot();
            statusClient.doStatus(new File(localRepoRoot), SVNRevision.WORKING, SVNDepth.INFINITY,
                    false, false, false, false, status -> {
                        SVNStatusType nodeStatus = status.getNodeStatus();
                        CommitLogFile localFile = new CommitLogFile();
                        if (SVNNodeKind.DIR.equals(status.getKind())) {
                            return;
                        }
                        File file = status.getFile();
                        if (file.isDirectory()) {
                            return;
                        }
                        String localAbsPath = file.getAbsolutePath();
                        long lastModifyTime = file.lastModified();
                        localFile.setLocalAbsPath(localAbsPath);
                        String relPath = PathUtils.toRelativePath(localAbsPath, localRepoRoot);
                        localFile.setLocalRelPath(relPath);
                        localFile.setLastModifyTime(lastModifyTime);
                        if (nodeStatus.equals(SVNStatusType.STATUS_UNVERSIONED) || nodeStatus.equals(SVNStatusType.STATUS_ADDED)) {
                            localFile.setAction(EasyCommitActionEnum.ADD);
                        } else if (nodeStatus.equals(SVNStatusType.STATUS_DELETED) || nodeStatus.equals(SVNStatusType.STATUS_MISSING)) {
                            localFile.setAction(EasyCommitActionEnum.DELETE);
                        } else if (nodeStatus.equals(SVNStatusType.STATUS_REPLACED)) {
                            localFile.setAction(EasyCommitActionEnum.REPLACE);
                        } else {
                            localFile.setAction(EasyCommitActionEnum.MODIFY);
                        }
                        int extensionIndex = localAbsPath.lastIndexOf(".");
                        if (extensionIndex != -1) {
                            String extension = localAbsPath.substring(extensionIndex + 1);
                            localFile.setExtension(extension);
                        }
                        localFile.setRepoAbsPath(localAbsPath);
                        list.add(localFile);
                    }, null);
        } catch (SVNException e) {
            log.error(Messages.log("core.svn.log.localStatusFailed"), e);
        }
        return list;
    }
}
