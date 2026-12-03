package com.easy.deploy.core.repo;

import com.easy.deploy.core.i18n.Messages;

import com.easy.deploy.core.global.event.alert.EasyGlobalAlertUtils;
import com.easy.deploy.core.reader.beans.config.MultiRepositoryConfig;
import com.easy.deploy.core.reader.constant.EasyRepoConstant;
import com.easy.deploy.core.reader.manager.MultiRepoManager;
import com.easy.deploy.core.reader.security.RSAUtils;
import com.easy.deploy.core.repo.bean.LocalRepoInfo;
import com.easy.deploy.util.SpringContextUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.tmatesoft.svn.core.SVNException;
import org.tmatesoft.svn.core.SVNURL;
import org.tmatesoft.svn.core.wc.SVNClientManager;
import org.tmatesoft.svn.core.wc.SVNStatus;
import org.tmatesoft.svn.core.wc.SVNStatusClient;

import java.io.File;

public class SVNLocalRepositoryReader implements ILocalRepositoryReader{

    private static final Logger log = LoggerFactory.getLogger(SVNLocalRepositoryReader.class);
    @Override
    public LocalRepoInfo read(String localDir) {
        LocalRepoInfo repoInfo = new LocalRepoInfo();
        File workingCopyDir = new File(localDir);
        if (!workingCopyDir.exists()) {
            return repoInfo;
//            throw new RuntimeException("目录不存在：" + localDir);
        }
        // 创建 SVN 客户端管理器
        SVNClientManager clientManager = SVNClientManager.newInstance();

        // 获取状态信息
        SVNStatusClient statusClient = clientManager.getStatusClient();
        try {
            // 获取工作副本根目录下的状态
            SVNStatus status = statusClient.doStatus(workingCopyDir, false);
            String branchName = genBranchName(status.getRemoteURL());
            repoInfo.setRepoName(workingCopyDir.getName());
            repoInfo.setBranchName(branchName);
            repoInfo.setType(EasyRepoConstant.REPO_TYPE_SVN);
            MultiRepoManager multiRepoManager = SpringContextUtil.getBean(MultiRepoManager.class);
            MultiRepositoryConfig multiRepositoryConfig = multiRepoManager.getRepoConfigMap().get(branchName);
            if (multiRepositoryConfig != null) {
                repoInfo.setUsername(multiRepositoryConfig.getRepositoryConfig().getUsername());
                String password = "";
                try {
                    password = RSAUtils.decrypt(multiRepositoryConfig.getRepositoryConfig().getPassword());
                } catch (Exception e) {
                    log.error(Messages.log("core.svn.log.decryptFailed"), e);
                }
                repoInfo.setPassword(password);
            }
        } catch (SVNException e) {
            EasyGlobalAlertUtils.fireAlertEvent(e.getMessage());
            log.error(Messages.log("core.svn.log.localRepoFailed"), e);
        }
        return repoInfo;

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
