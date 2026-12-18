package com.easy.deploy.core.deploy.sync;

import com.easy.deploy.core.deploy.channel.RemoteOperations;
import com.easy.deploy.core.deploy.channel.RemoteSession;
import com.easy.deploy.core.deploy.channel.RemoteSessionFactory;
import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.core.deploy.manager.backup.EasyBackupManager;
import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.easy.deploy.core.ssh.EasySshClient;
import com.easy.deploy.core.ssh.EasySshException;
import com.easy.deploy.core.ssh.EasySshExecResult;
import com.easy.deploy.core.util.LocalUserResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;

/**
 * 同步部署核心（桌面端与 MCP Server 共用）
 * 安全带逻辑：dryRun 仅出变更计划；正式执行时先备份将被覆盖的远程文件再上传。
 * 备份记录复用 EasyBackupManager 落库（easy_backup_task / easy_backup_file_list），
 * 调用方共用同一张备份账本，可据此回滚。
 *
 * 与 EasyFileDeployer 的关系：EasyFileDeployer 是面向桌面UI的异步流程（事件通知、热部署），
 * 本类是同步RPC语义的编排，供MCP等无UI场景直接使用。
 * 远程操作经 RemoteSessionFactory 通道抽象（SFTP 或 Agent）。
 */
@Service
public class EasySyncDeployService {

    private static final Logger log = LoggerFactory.getLogger(EasySyncDeployService.class);

    /** 远程备份/命令执行超时（毫秒） */
    private long sshReadTimeoutMs = 30000;

    private final EasyBackupManager backupManager;
    private final RemoteSessionFactory channelFactory;

    public EasySyncDeployService(EasyBackupManager backupManager, RemoteSessionFactory channelFactory) {
        this.backupManager = backupManager;
        this.channelFactory = channelFactory;
    }

    /**
     * 部署文件到远程目录
     *
     * @param host       已解析的主机配置
     * @param localFiles 本地文件绝对路径列表
     * @param remoteDir  远程目标目录（调用方负责安全校验）
     * @param dryRun     true=只返回变更计划；false=备份后实际上传
     */
    public EasySyncDeployResult deploy(HostServerConfig host, List<String> localFiles,
                                       String remoteDir, boolean dryRun) {
        return deploy(host, localFiles, remoteDir, dryRun, false);
    }

    public EasySyncDeployResult deploy(HostServerConfig host, List<String> localFiles,
                                       String remoteDir, boolean dryRun, boolean verifyPaths) {
        if (localFiles == null || localFiles.isEmpty()) {
            throw new EasySshException(Messages.get("sync.localFilesRequired"));
        }
        String targetDir = remoteDir;

        // 本地文件预检（dryRun 与正式执行共用，任何写操作前先失败）
        EasySyncDeployResult result = baseResult(host, targetDir, dryRun);
        for (String localFile : localFiles) {
            EasySyncDeployFileItem item = new EasySyncDeployFileItem(localFile);
            try {
                Path path = Paths.get(localFile);
                if (!Files.isRegularFile(path)) {
                    item.setPrecheckOk(false);
                    item.setError(Messages.get("sync.localFileMissing"));
                } else {
                    item.setSize(Files.size(path));
                    item.setRemotePath(targetDir + "/" + path.getFileName().toString());
                }
            } catch (Exception e) {
                item.setPrecheckOk(false);
                item.setError(Messages.get("sync.localFileCheckFailed", e.getMessage()));
            }
            result.getFiles().add(item);
        }

        if (dryRun) {
            result.setMessage(Messages.get("sync.dryRun"));
            return result;
        }

        boolean allPrecheckOk = result.getFiles().stream().allMatch(EasySyncDeployFileItem::isPrecheckOk);
        if (!allPrecheckOk) {
            result.setSuccess(false);
            result.setMessage(Messages.get("sync.precheckFailed"));
            return result;
        }

        if (host.getBackupDir() == null || host.getBackupDir().isBlank()) {
            throw new EasySshException(Messages.get("sync.backupDirMissing", host.getIp()));
        }

        return doDeploy(host, targetDir, result, verifyPaths);
    }

    /**
     * 正式部署：建备份任务 → 逐文件备份已存在的远程文件 → 上传
     */
    private EasySyncDeployResult doDeploy(HostServerConfig host, String targetDir,
                                          EasySyncDeployResult result, boolean verifyPaths) {
        RemoteSession session = null;
        RemoteOperations ops = null;
        try {
            session = channelFactory.open(host);
            ops = session.newChannel();

            // 共用备份账本：一次部署对应一个备份任务
            String taskId = backupManager.createBackupTask(host.getIp(), host.getPort(), host.getUsername());
            if (taskId == null) {
                throw new EasySshException(Messages.get("sync.backupTaskFailed"));
            }
            String backupRoot = buildBackupRoot(host, verifyPaths ? taskId : null);

            int successCount = 0;
            List<EasySyncDeployFileItem> items = result.getFiles();
            for (EasySyncDeployFileItem item : items) {
                try {
                    String remotePath = item.getRemotePath();
                    String backupPath = backupRoot + "/" + remotePath.substring(targetDir.length() + 1);
                    // 已存在的远程文件先备份（cp -p 保留属性），并落库备份记录
                    boolean exists = verifyPaths ? ops.verifyPath(remotePath, false) : ops.stat(remotePath).exists();
                    if (exists) {
                        if (verifyPaths) {
                            if (ops.verifyPath(backupPath, false)) throw new IllegalStateException("Backup already exists");
                            ops.mkdirs(backupRoot);
                        } else {
                            ops.ensureParentDir(backupPath);
                        }
                        EasySshExecResult cpResult = session.exec(
                                "cp -p " + EasySshClient.escapeShellArg(remotePath)
                                        + " " + EasySshClient.escapeShellArg(backupPath),
                                sshReadTimeoutMs);
                        if (cpResult.getExitCode() != 0) {
                            throw new EasySshException(Messages.get("sync.backupCommandFailed",
                                    cpResult.getExitCode(), cpResult.getStderr()));
                        }
                        if (!verifyPaths) backupManager.saveBackupFileInfo(taskId, remotePath, backupPath);
                        item.setBackedUpTo(backupPath);
                    } else if (!verifyPaths) {
                        // 远端本不存在的文件记为新增（is_new=1），回滚时应删除
                        backupManager.saveBackupFileInfo(taskId, remotePath, backupPath, true);
                    }

                    // 上传
                    if (verifyPaths) {
                        backupManager.recordBackupFile(taskId, remotePath, backupPath, !exists);
                        ops.mkdirs(targetDir);
                    } else {
                        ops.ensureParentDir(remotePath);
                    }
                    ops.upload(Paths.get(item.getLocalFile()), remotePath);
                    item.setRemoteSize(ops.stat(remotePath).getSize());
                    item.setUploaded(true);
                    successCount++;
                } catch (Exception e) {
                    log.warn(Messages.log("sync.log.deployFileFailed"), item.getLocalFile(), item.getRemotePath(), e.getMessage());
                    item.setUploaded(false);
                    item.setError(e.getMessage());
                }
            }

            result.setBackupTaskId(taskId);
            result.setBackupDir(backupRoot);
            result.setSuccess(successCount == items.size());
            result.setMessage(Messages.get("sync.result", items.size(), successCount));
            return result;
        } finally {
            if (ops != null) {
                ops.close();
            }
            if (session != null) {
                session.close();
            }
        }
    }

    /**
     * 构造远程备份根目录，与 EasyFileDeployer 保持同一格式：
     * {backupDir}/{操作系统用户}/{yyyy-MM-dd}/{HHmmssSSS}
     */
    private String buildBackupRoot(HostServerConfig host, String scopedTaskId) {
        String user = scopedTaskId == null ? LocalUserResolver.resolve("unknown") : "mcp";
        String time = new SimpleDateFormat("yyyy-MM-dd/HHmmssSSS").format(new Date());
        String backupDir = host.getBackupDir();
        while (backupDir.endsWith("/")) {
            backupDir = backupDir.substring(0, backupDir.length() - 1);
        }
        return backupDir + "/" + user + "/" + time + (scopedTaskId == null ? "" : "-" + scopedTaskId);
    }

    private EasySyncDeployResult baseResult(HostServerConfig host, String targetDir, boolean dryRun) {
        EasySyncDeployResult result = new EasySyncDeployResult();
        result.setSuccess(true);
        result.setDryRun(dryRun);
        result.setHost(host.getIp() + ":" + host.getPort());
        result.setHostDisplayName(host.getDisplayName());
        result.setRemoteDir(targetDir);
        return result;
    }

    public long getSshReadTimeoutMs() {
        return sshReadTimeoutMs;
    }

    public void setSshReadTimeoutMs(long sshReadTimeoutMs) {
        this.sshReadTimeoutMs = sshReadTimeoutMs;
    }
}
