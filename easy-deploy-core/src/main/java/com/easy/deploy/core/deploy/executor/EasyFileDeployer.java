package com.easy.deploy.core.deploy.executor;

import com.easy.deploy.config.DeployProperties;
import com.easy.deploy.core.deploy.bean.EasyDeployFile;
import com.easy.deploy.core.deploy.event.EasyDeployEvent;
import com.easy.deploy.core.deploy.event.EasyDeployListener;
import com.easy.deploy.core.deploy.hook.EasyHookExecutor;
import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.core.deploy.hook.EasyHookResult;
import com.easy.deploy.core.deploy.incremental.EasyChangeSummary;
import com.easy.deploy.core.deploy.incremental.EasyFileChangeDetector;
import com.easy.deploy.core.deploy.manager.backup.EasyBackupManager;
import com.easy.deploy.core.deploy.util.SftpUtils;
import com.easy.deploy.core.reader.beans.config.EasyHostHookConfig;
import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.easy.deploy.core.reader.beans.config.MultiRepositoryConfig;
import com.easy.deploy.core.reader.manager.MultiRepoManager;
import com.easy.deploy.core.reader.manager.db.HostHookDAO;
import com.easy.deploy.core.ssh.EasySshClient;
import com.easy.deploy.core.ssh.EasySshExecResult;
import com.easy.deploy.core.util.LocalUserResolver;
import com.easy.deploy.core.deploy.bean.EasyLogMessage;
import com.jcraft.jsch.ChannelSftp;
import com.jcraft.jsch.Session;
import com.jcraft.jsch.SftpException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 文件部署执行器
 * Spring Bean管理
 *
 * 并发模型：主机间由静态线程池并行；单主机内文件级并发上传，
 * 每个上传工作线程持有独立的SFTP通道（JSch通道非线程安全），共享SSH会话。
 */
@Service
public class EasyFileDeployer {

    private static final Logger log = LoggerFactory.getLogger(EasyFileDeployer.class);
    private static final ThreadPoolExecutor pool = new ThreadPoolExecutor(5, 10, 10, TimeUnit.SECONDS, new ArrayBlockingQueue<>(20));

    private static final List<EasyDeployListener> messageListeners = new CopyOnWriteArrayList<>();
    private static final List<EasyDeployListener> hostDeploySuccessListeners = new CopyOnWriteArrayList<>();
    private static final List<EasyDeployListener> hostDeployFailedListeners = new CopyOnWriteArrayList<>();

    private static EasyBackupManager easyBackupManager;

    private static HostHookDAO hostHookDAO;

    private static MultiRepoManager multiRepoManager;

    private static EasySshClient easySshClient;

    private static DeployProperties deployProperties;

    @Autowired
    public void setEasyBackupManager(EasyBackupManager easyBackupManager) {
        EasyFileDeployer.easyBackupManager = easyBackupManager;
    }

    @Autowired
    public void setHostHookDAO(HostHookDAO hostHookDAO) {
        EasyFileDeployer.hostHookDAO = hostHookDAO;
    }

    @Autowired
    public void setMultiRepoManager(MultiRepoManager multiRepoManager) {
        EasyFileDeployer.multiRepoManager = multiRepoManager;
    }

    @Autowired
    public void setEasySshClient(EasySshClient easySshClient) {
        EasyFileDeployer.easySshClient = easySshClient;
    }

    @Autowired
    public void setDeployProperties(DeployProperties deployProperties) {
        EasyFileDeployer.deployProperties = deployProperties;
    }

    private static int uploadConcurrency() {
        return deployProperties != null ? Math.max(1, deployProperties.getUploadConcurrency()) : 1;
    }

    public static void deploy(List<EasyDeployFile> easyDeployFileList, List<HostServerConfig> selectedHostList, boolean hostDeploy) {
        log.info(Messages.log("deploy.log.start"), easyDeployFileList.size(), selectedHostList.size(), hostDeploy);
        for (HostServerConfig serverHost: selectedHostList) {
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd/HHmmssSSS");
            String time = sdf.format(new Date());
            String remoteBackupDir = serverHost.getBackupDir() + "/" + LocalUserResolver.resolve("unknown") + "/" + time;
            pool.execute(() -> deployToHost(easyDeployFileList, serverHost, remoteBackupDir, hostDeploy));
        }
    }

    private static void deployToHost(List<EasyDeployFile> easyDeployFileList, HostServerConfig serverHost,
                                     String remoteBackupDir, boolean hostDeploy) {
        boolean allSuccess = true;
        boolean failed = false;
        Session session = null;
        ChannelSftp sftp = null;
        log.info(Messages.log("deploy.log.hostStart"), serverHost.getDisplayName(), serverHost.getIp(), serverHost.getPort());
        try {
            // 加载主机钩子配置（未配置时使用默认：增量同步开启、无钩子，行为与旧版本一致）
            EasyHostHookConfig hookConfig = loadHookConfig(serverHost);

            // 前置钩子：本地执行，备份前执行，失败则中止部署
            if (hookConfig.hasPreHook()) {
                EasyHookResult preHookResult = runPreHook(serverHost, hookConfig);
                if (!preHookResult.isSuccess()) {
                    fireDeployEvent(Messages.get("deploy.preHookFailed", serverHost.getDisplayName(), preHookResult.getErrorMessage()));
                    String outputTail = tailLines(preHookResult.getOutput(), 5);
                    if (!outputTail.isEmpty()) {
                        fireDeployEvent(Messages.get("deploy.preHookOutputTail", outputTail));
                    }
                    log.error(Messages.log("deploy.log.preHookFailed"), serverHost.getDisplayName(), preHookResult.getErrorMessage());
                    failed = true;
                    fireHostDeployFailedEvent(new RuntimeException(Messages.get("deploy.preHookFailedShort", preHookResult.getErrorMessage())));
                    return;
                }
                fireDeployEvent(Messages.get("deploy.preHookSucceeded", serverHost.getDisplayName()));
                log.info(Messages.log("deploy.log.preHookSucceeded"), serverHost.getDisplayName());
            }

            // 统一SSH入口：主机密钥校验、密码/私钥认证均在 EasySshClient 内处理
            session = easySshClient.openSession(serverHost);
            log.debug(Messages.log("deploy.log.sshConnected"), serverHost.getDisplayName());
            sftp = easySshClient.openSftp(session);

            fireDeployEvent(Messages.get("deploy.hostStart", serverHost.getDisplayName()));
            String taskId = easyBackupManager.createBackupTask(serverHost.getIp(), serverHost.getPort(), serverHost.getUsername());
            log.debug(Messages.log("deploy.log.backupTaskCreated"), taskId);

            // 增量同步：上传前与远程对比，只上传有变化的文件（新增+变更）
            List<EasyDeployFile> filesToDeploy = easyDeployFileList;
            if (hookConfig.isIncrementalSyncEnabled()) {
                EasyChangeSummary changeSummary = new EasyFileChangeDetector()
                        .detect(session, easySshClient, serverHost, easyDeployFileList, uploadConcurrency());
                fireDeployEvent(Messages.get("deploy.incrementalSummary", serverHost.getDisplayName(), changeSummary.summaryText()));
                filesToDeploy = changeSummary.filesToUpload();
                if (filesToDeploy.isEmpty()) {
                    fireDeployEvent(Messages.get("deploy.allUpToDate", serverHost.getDisplayName()));
                }
            }

            // 备份修改的文件并并发上传（增量同步开启时，只处理变更集，被跳过的文件不进备份清单）
            UploadOutcome outcome = uploadFiles(serverHost, filesToDeploy, taskId, remoteBackupDir, session, hostDeploy);
            allSuccess = outcome.allSuccess;

            // 后置钩子：远程SSH执行，全部文件上传完成后执行，失败只告警不回滚
            if (hookConfig.hasPostHook()) {
                if (allSuccess) {
                    EasyHookResult postHookResult = runPostHook(serverHost, hookConfig, session);
                    if (postHookResult.isSuccess()) {
                        fireDeployEvent(Messages.get("deploy.postHookSucceeded", serverHost.getDisplayName()));
                        log.info(Messages.log("deploy.log.postHookSucceeded"), serverHost.getDisplayName());
                    } else {
                        fireDeployEvent(Messages.get("deploy.postHookFailed", serverHost.getDisplayName(), postHookResult.getErrorMessage()));
                        String outputTail = tailLines(postHookResult.getOutput(), 5);
                        if (!outputTail.isEmpty()) {
                            fireDeployEvent(Messages.get("deploy.postHookOutputTail", outputTail));
                        }
                        log.warn(Messages.log("deploy.log.postHookFailed"), serverHost.getDisplayName(), postHookResult.getErrorMessage());
                    }
                } else {
                    fireDeployEvent(Messages.get("deploy.postHookSkipped", serverHost.getDisplayName()));
                    log.warn(Messages.log("deploy.log.postHookSkipped"), serverHost.getDisplayName());
                }
            }

            if (hostDeploy && !outcome.hotAllSuccess) {
                fireDeployEvent(Messages.get("deploy.hotDeployPartial", serverHost.getDisplayName()));
                log.warn(Messages.log("deploy.log.hotDeployPartial"), serverHost.getDisplayName());
            } else if (hostDeploy) {
                fireDeployEvent(Messages.get("deploy.hostDoneWithHotDeploy", serverHost.getDisplayName()));
                log.info(Messages.log("deploy.log.hostDoneWithHotDeploy"), serverHost.getDisplayName());
            } else {
                fireDeployEvent(Messages.get(allSuccess ? "deploy.hostDone" : "deploy.hostPartiallyFailed", serverHost.getDisplayName()));
                log.info(Messages.log("deploy.log.hostDone"), serverHost.getDisplayName(), allSuccess);
            }

            // 部署成功后异步清理过期备份（失败仅记日志，不影响部署结果）
            if (allSuccess) {
                Thread cleaner = new Thread(() -> easyBackupManager.cleanExpiredBackups(), "easy-backup-cleaner");
                cleaner.setDaemon(true);
                cleaner.start();
            }
            log.debug(Messages.log("deploy.log.sshClosed"), serverHost.getDisplayName());
        } catch (Exception e) {
            fireDeployEvent(serverHost.getDisplayName() + " " + e.getMessage());
            log.error(Messages.log("deploy.log.deployError"), serverHost.getDisplayName(), e);
            failed = true;
            fireHostDeployFailedEvent(e);
        } finally {
            easySshClient.closeQuietly(sftp);
            easySshClient.closeQuietly(session);
            // 每台主机只触发一次完成事件：成功路径到此处才报成功，失败路径已报失败
            if (!failed) {
                fireHostDeploySuccessEvent();
            }
        }
    }

    /**
     * 单台主机的上传结果
     */
    private static class UploadOutcome {
        boolean allSuccess = true;
        boolean hotAllSuccess = true;
    }

    /**
     * 并发上传文件：工作线程各自持有独立SFTP通道，按文件粒度执行 备份->上传->热部署
     */
    private static UploadOutcome uploadFiles(HostServerConfig serverHost, List<EasyDeployFile> filesToDeploy,
                                             String taskId, String remoteBackupDir, Session session, boolean hostDeploy) {
        UploadOutcome outcome = new UploadOutcome();
        if (filesToDeploy.isEmpty()) {
            return outcome;
        }
        int total = filesToDeploy.size();
        int workers = Math.min(uploadConcurrency(), total);
        AtomicInteger doneCount = new AtomicInteger();
        AtomicBoolean allSuccess = new AtomicBoolean(true);
        AtomicBoolean hotAllSuccess = new AtomicBoolean(true);

        ExecutorService uploadPool = Executors.newFixedThreadPool(workers, runnable -> {
            Thread thread = new Thread(runnable, "easy-upload-worker");
            thread.setDaemon(true);
            return thread;
        });
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (EasyDeployFile file : filesToDeploy) {
                futures.add(uploadPool.submit(() -> {
                    ChannelSftp workerSftp = null;
                    try {
                        workerSftp = easySshClient.openSftp(session);
                        fileBackup(taskId, file, serverHost, remoteBackupDir, workerSftp, session);
                        boolean deploySuccess = deployAfterBackup(file, serverHost, workerSftp);
                        if (!deploySuccess) {
                            allSuccess.set(false);
                        }
                        int finished = doneCount.incrementAndGet();
                        fireDeployEvent(Messages.get("deploy.uploadProgress",
                                serverHost.getDisplayName(), finished, total));
                        if (hostDeploy) {
                            boolean hotDeploySuccess = hotLoadingAfterDeploy(serverHost, file, session);
                            if (!hotDeploySuccess) {
                                hotAllSuccess.set(false);
                            }
                        }
                    } catch (Exception e) {
                        allSuccess.set(false);
                        fireDeployEvent(serverHost.getDisplayName() + " " + file.getRemoteFilePath() + " " + e.getMessage());
                        log.error(Messages.log("deploy.log.deployError"), serverHost.getDisplayName(), e);
                    } finally {
                        easySshClient.closeQuietly(workerSftp);
                    }
                }));
            }
            for (Future<?> future : futures) {
                try {
                    future.get();
                } catch (Exception e) {
                    allSuccess.set(false);
                    log.error(Messages.log("deploy.log.deployError"), serverHost.getDisplayName(), e);
                }
            }
        } finally {
            uploadPool.shutdown();
        }
        outcome.allSuccess = allSuccess.get();
        outcome.hotAllSuccess = hotAllSuccess.get();
        return outcome;
    }

    /**
     * 加载主机钩子配置
     * 未配置或查询失败时返回默认配置（增量同步开启、无钩子），保证与旧版本行为一致
     */
    private static EasyHostHookConfig loadHookConfig(HostServerConfig serverHost) {
        EasyHostHookConfig defaultConfig = new EasyHostHookConfig(serverHost.getId());
        if (hostHookDAO == null || serverHost.getId() <= 0) {
            return defaultConfig;
        }
        try {
            EasyHostHookConfig hookConfig = hostHookDAO.findByHostId(serverHost.getId());
            return hookConfig != null ? hookConfig : defaultConfig;
        } catch (Exception e) {
            log.warn(Messages.log("deploy.log.hookConfigLoadFailed"), serverHost.getId(), e);
            return defaultConfig;
        }
    }

    /**
     * 执行前置钩子（本地执行，执行目录为本地仓库根目录）
     */
    private static EasyHookResult runPreHook(HostServerConfig serverHost, EasyHostHookConfig hookConfig) {
        String workDir = resolveLocalRepoRoot();
        fireDeployEvent(Messages.get("deploy.preHookStart", serverHost.getDisplayName(), hookConfig.getPreHook()));
        log.info(Messages.log("deploy.log.preHookStart"), serverHost.getDisplayName(), hookConfig.getPreHook(), workDir);
        return EasyHookExecutor.executeLocal(hookConfig.getPreHook(), workDir, hookConfig.getHookTimeoutSeconds(),
                line -> log.debug(Messages.log("deploy.log.preHookOutput"), line));
    }

    /**
     * 执行后置钩子（远程SSH执行）
     */
    private static EasyHookResult runPostHook(HostServerConfig serverHost, EasyHostHookConfig hookConfig, Session session) {
        fireDeployEvent(Messages.get("deploy.postHookStart", serverHost.getDisplayName(), hookConfig.getPostHook()));
        log.info(Messages.log("deploy.log.postHookStart"), serverHost.getDisplayName(), hookConfig.getPostHook());
        return EasyHookExecutor.executeRemote(session, hookConfig.getPostHook(), hookConfig.getHookTimeoutSeconds(),
                line -> log.debug(Messages.log("deploy.log.postHookOutput"), line));
    }

    /**
     * 获取本地仓库根目录（前置钩子的执行目录）
     */
    private static String resolveLocalRepoRoot() {
        try {
            if (multiRepoManager != null) {
                MultiRepositoryConfig currentRepo = multiRepoManager.getCurrentRepo();
                if (currentRepo != null && currentRepo.getRepositoryConfig() != null) {
                    return currentRepo.getRepositoryConfig().getLocalRepoRoot();
                }
            }
        } catch (Exception e) {
            log.warn(Messages.log("deploy.log.repoRootFailed"), e);
        }
        return null;
    }

    /**
     * 截取输出的末尾几行，用于失败时展示关键信息
     */
    private static String tailLines(String output, int maxLines) {
        if (output == null || output.isEmpty()) {
            return "";
        }
        String[] lines = output.split("\n");
        StringBuilder sb = new StringBuilder();
        int start = Math.max(0, lines.length - maxLines);
        for (int i = start; i < lines.length; i++) {
            sb.append(lines[i]).append('\n');
        }
        return sb.toString().trim();
    }

    private static void fileBackup(String taskId, EasyDeployFile file, HostServerConfig serverHost,
                                   String remoteBackupDir, ChannelSftp sftp, Session session) {
        String remoteFilePath = serverHost.getBaseDir() + "/" + file.getRemoteFilePath();
        String remoteBackupPath = remoteBackupDir + "/" + file.getRemoteFilePath();
        fireDeployEvent(serverHost.getDisplayName() + " " + remoteFilePath + "-> " + remoteBackupPath);
        log.debug(Messages.log("deploy.log.backupFile"), remoteFilePath, remoteBackupPath);
        try {
            sftp.stat(remoteFilePath);
        } catch (SftpException e) {
            // 远端不存在：记录为新增文件（is_new=1），回滚时应删除而非还原
            easyBackupManager.saveBackupFileInfo(taskId, remoteFilePath, remoteBackupPath, true);
            fireDeployEvent(Messages.get("deploy.backupNotNeeded", serverHost.getDisplayName(), remoteFilePath));
            log.debug(Messages.log("deploy.log.backupNotNeeded"), remoteFilePath);
            return;
        }
        // 文件已存在，备份到指定目录（等待cp结束并检查退出码，避免备份未完成就覆盖）
        try {
            SftpUtils.ensureParentDirExists(sftp, remoteBackupPath);
            String command = "cp -p " + EasySshClient.escapeShellArg(remoteFilePath)
                    + " " + EasySshClient.escapeShellArg(remoteBackupPath);
            EasySshExecResult result = easySshClient.exec(session, command, 60000);
            if (result.getExitCode() == 0) {
                easyBackupManager.saveBackupFileInfo(taskId, remoteFilePath, remoteBackupPath, false);
                fireDeployEvent(Messages.get("deploy.backupSucceeded", serverHost.getDisplayName(), remoteFilePath));
                log.info(Messages.log("deploy.log.backupSucceeded"), remoteFilePath, remoteBackupPath);
            } else {
                fireDeployEvent(Messages.get("deploy.backupFailed", serverHost.getDisplayName(), remoteFilePath));
                log.error(Messages.log("deploy.log.backupFailedExit"), remoteFilePath, result.getExitCode(), result.getStderr());
            }
        } catch (Exception e) {
            fireDeployEvent(Messages.get("deploy.backupFailed", serverHost.getDisplayName(), remoteFilePath));
            log.error(Messages.log("deploy.log.backupError"), serverHost.getDisplayName(), remoteFilePath, e);
        }
    }

    /**
     * 备份后发布
     */
    private static boolean deployAfterBackup(EasyDeployFile file, HostServerConfig serverHost, ChannelSftp sftp) throws SftpException, IOException {
        String remoteFilePath = serverHost.getBaseDir() + "/" + file.getRemoteFilePath();

        // 使用SftpUtils统一处理目录创建
        SftpUtils.ensureParentDirExists(sftp, remoteFilePath);
        // 上传文件
        File local = new File(file.getLocalBinaryFileAbsPath());
        if (local.isFile()) {
            fireDeployEvent(Messages.get("deploy.uploadStart", serverHost.getDisplayName(), file.getLocalBinaryFileAbsPath()));
            log.debug(Messages.log("deploy.log.uploadStart"), file.getLocalBinaryFileAbsPath(), remoteFilePath);
            sftp.put(Files.newInputStream(local.toPath()), remoteFilePath);
            fireDeployEvent(Messages.get("deploy.uploadSucceeded", serverHost.getDisplayName(), file.getLocalBinaryFileAbsPath()));
            log.info(Messages.log("deploy.log.uploadSucceeded"), remoteFilePath);
        } else {
            fireDeployEvent(Messages.get("deploy.localFileMissing", serverHost.getDisplayName(), file.getLocalBinaryFileAbsPath()));
            log.warn(Messages.log("deploy.log.localFileMissing"), file.getLocalBinaryFileAbsPath());
            return false;
        }
        return true;
    }

    public static boolean hotLoadingAfterDeploy(HostServerConfig host, EasyDeployFile easyDeployFile, Session session) throws IOException {
        log.debug(Messages.log("deploy.log.hotDeployStart"), host.getDisplayName(), easyDeployFile.getRemoteFilePath());
        try {
            com.jcraft.jsch.ChannelExec exec = (com.jcraft.jsch.ChannelExec) session.openChannel("exec");
            String command = String.format("retransform.sh %s", easyDeployFile.getRemoteFilePath());
            exec.setCommand(command);
            exec.connect();
            InputStream inputStream = exec.getInputStream();
            BufferedReader br = new BufferedReader(new InputStreamReader(inputStream, "GBK"));
            String s;
            while ((s = br.readLine()) != null) {
                log.debug(Messages.log("deploy.log.hotDeployOutput"), s);
                if (s.contains("更新成功") || s.contains("还未加载进JVM，直接替换即可，无需后续操作!")) { // i18n-ignore: retransform.sh 输出的协议文字
                    fireDeployEvent(Messages.get("deploy.hotDeploySucceeded", host.getDisplayName(), easyDeployFile.getRemoteFilePath()));
                    log.info(Messages.log("deploy.log.hotDeploySucceeded"), easyDeployFile.getRemoteFilePath());
                    break;
                }
                // 如果GBK解析失败，重新使用UTF-8转码
                s = new String(s.getBytes("GBK"), StandardCharsets.UTF_8);
                log.debug(Messages.log("deploy.log.hotDeployOutputUtf8"), s);
                if (s.contains("更新成功") || s.contains("还未加载进JVM，直接替换即可，无需后续操作!")) { // i18n-ignore: retransform.sh 输出的协议文字
                    fireDeployEvent(Messages.get("deploy.hotDeploySucceeded", host.getDisplayName(), easyDeployFile.getRemoteFilePath()));
                    log.info(Messages.log("deploy.log.hotDeploySucceeded"), easyDeployFile.getRemoteFilePath());
                    break;
                }
            }
            exec.disconnect();
            return true;
        } catch (Exception e) {
            fireDeployEvent(Messages.get("deploy.hotDeployFailed", host.getDisplayName(), easyDeployFile.getRemoteFilePath()));
            log.error(Messages.log("deploy.log.hotDeployFailed"), host.getDisplayName(), easyDeployFile.getRemoteFilePath(), e);
        }
        return false;
    }

    public static void addMessageListener(EasyDeployListener listener) {
        messageListeners.add(listener);
    }

    public static void fireDeployEvent(String message) {
        for (EasyDeployListener listener : messageListeners) {
            EasyLogMessage logMessage = new EasyLogMessage(message);
            listener.onMessage(new EasyDeployEvent(logMessage));
        }
    }

    public static void fireDeployEvent(EasyLogMessage message) {
        for (EasyDeployListener listener : messageListeners) {
            listener.onMessage(new EasyDeployEvent(message));
        }
    }

    public static void addHostDeploySuccessListener(EasyDeployListener listener) {
        hostDeploySuccessListeners.add(listener);
    }

    public static void removeHostDeploySuccessListener(EasyDeployListener listener) {
        hostDeploySuccessListeners.remove(listener);
    }

    public static void fireHostDeploySuccessEvent() {
        for (EasyDeployListener listener : hostDeploySuccessListeners) {
            listener.onMessage(new EasyDeployEvent(new EasyLogMessage("")));
        }
    }

    public static void addHostDeployFailedListener(EasyDeployListener listener) {
        hostDeployFailedListeners.add(listener);
    }

    public static void removeHostDeployFailedListener(EasyDeployListener listener) {
        hostDeployFailedListeners.remove(listener);
    }

    public static void fireHostDeployFailedEvent(Exception e) {
        for (EasyDeployListener listener : hostDeployFailedListeners) {
            listener.onMessage(new EasyDeployEvent(new EasyLogMessage(e.getMessage(), false)));
        }
    }
}
