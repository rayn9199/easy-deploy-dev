package com.easy.deploy.core.deploy.executor;

import com.jcraft.jsch.*;
import com.easy.deploy.core.deploy.bean.EasyDeployFile;
import com.easy.deploy.core.deploy.event.EasyDeployEvent;
import com.easy.deploy.core.deploy.event.EasyDeployListener;
import com.easy.deploy.core.deploy.hook.EasyHookExecutor;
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
import com.easy.deploy.core.reader.security.RSAUtils;
import com.easy.deploy.core.util.LocalUserResolver;
import com.easy.deploy.core.deploy.bean.EasyLogMessage;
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
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * 文件部署执行器
 * Spring Bean管理
 */
@Service
public class EasyFileDeployer {

    private static final Logger log = LoggerFactory.getLogger(EasyFileDeployer.class);
    private static final ThreadPoolExecutor pool = new ThreadPoolExecutor(5, 10, 10, TimeUnit.SECONDS, new ArrayBlockingQueue<>(20));

    private static final List<EasyDeployListener> messageListeners = new ArrayList<>();
    private static final List<EasyDeployListener> hostDeploySuccessListeners = new ArrayList<>();
    private static final List<EasyDeployListener> hostDeployFailedListeners = new ArrayList<>();

    private static EasyBackupManager easyBackupManager;

    private static HostHookDAO hostHookDAO;

    private static MultiRepoManager multiRepoManager;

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

    public static void deploy(List<EasyDeployFile> easyDeployFileList, List<HostServerConfig> selectedHostList, boolean hostDeploy) {
        log.info("开始部署, 文件数量: {}, 主机数量: {}, 热部署: {}", easyDeployFileList.size(), selectedHostList.size(), hostDeploy);
        for (HostServerConfig serverHost: selectedHostList) {
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd/HHmmssSSS");
            String time = sdf.format(new Date());
            String remoteBackupDir = serverHost.getBackupDir() + "/" + LocalUserResolver.resolve("unknown") + "/" + time;
            pool.execute(() -> {
                boolean allSuccess = true;
                log.info("开始部署到主机: {}({}:{})", serverHost.getDisplayName(), serverHost.getIp(), serverHost.getPort());
                try {
                    // 加载主机钩子配置（未配置时使用默认：增量同步开启、无钩子，行为与旧版本一致）
                    EasyHostHookConfig hookConfig = loadHookConfig(serverHost);

                    // 前置钩子：本地执行，备份前执行，失败则中止部署
                    if (hookConfig.hasPreHook()) {
                        EasyHookResult preHookResult = runPreHook(serverHost, hookConfig);
                        if (!preHookResult.isSuccess()) {
                            fireDeployEvent("【错误】" + serverHost.getDisplayName() + " 前置钩子执行失败，已中止部署：" + preHookResult.getErrorMessage());
                            String outputTail = tailLines(preHookResult.getOutput(), 5);
                            if (!outputTail.isEmpty()) {
                                fireDeployEvent("【错误】前置钩子输出（末尾）：\n" + outputTail);
                            }
                            log.error("主机 {} 前置钩子执行失败，中止部署: {}", serverHost.getDisplayName(), preHookResult.getErrorMessage());
                            fireHostDeployFailedEvent(new RuntimeException("前置钩子执行失败: " + preHookResult.getErrorMessage()));
                            return;
                        }
                        fireDeployEvent(serverHost.getDisplayName() + " 前置钩子执行成功");
                        log.info("主机 {} 前置钩子执行成功", serverHost.getDisplayName());
                    }

                    JSch jsch = new JSch();
                    // 创建SSH会话
                    Session session = jsch.getSession(serverHost.getUsername(), serverHost.getIp(), Integer.parseInt(serverHost.getPort()));
                    session.setPassword(RSAUtils.decrypt(serverHost.getPassword()));
                    session.setTimeout(10000);
                    session.setConfig("StrictHostKeyChecking", "no");
                    session.connect();
                    log.debug("SSH会话连接成功: {}", serverHost.getDisplayName());

                    // 创建SSH通道
                    Channel channel = session.openChannel("sftp");
                    channel.connect();
                    ChannelSftp sftp = (ChannelSftp) channel;
                    fireDeployEvent(serverHost.getDisplayName() + " 开始发布");
                    boolean hotDeployAllSuccess = true;
                    String taskId = easyBackupManager.createBackupTask(serverHost.getIp(), serverHost.getPort(), serverHost.getUsername());
                    log.debug("创建备份任务: taskId={}", taskId);

                    // 增量同步：上传前与远程对比，只上传有变化的文件（新增+变更）
                    List<EasyDeployFile> filesToDeploy = easyDeployFileList;
                    if (hookConfig.isIncrementalSyncEnabled()) {
                        EasyChangeSummary changeSummary = new EasyFileChangeDetector().detect(session, sftp, serverHost, easyDeployFileList);
                        fireDeployEvent(serverHost.getDisplayName() + " 增量同步检测：" + changeSummary.summaryText());
                        filesToDeploy = changeSummary.filesToUpload();
                        if (filesToDeploy.isEmpty()) {
                            fireDeployEvent(serverHost.getDisplayName() + " 所有文件与远程一致，无需上传");
                        }
                    }

                    // 备份修改的文件（增量同步开启时，只处理变更集，被跳过的文件不进备份清单）
                    for (EasyDeployFile file: filesToDeploy) {
                        fileBackup(taskId, file, serverHost, remoteBackupDir, sftp, session);
                        boolean deploySuccess = deployAfterBackup(file, serverHost, sftp);
                        if (!deploySuccess) {
                            allSuccess = false;
                        }
                        if (hostDeploy) {
                            boolean hotDeploySuccess = hotLoadingAfterDeploy(serverHost, file, session);
                            if (!hotDeploySuccess) {
                                hotDeployAllSuccess = false;
                            }
                        }
                    }

                    // 后置钩子：远程SSH执行，全部文件上传完成后执行，失败只告警不回滚
                    if (hookConfig.hasPostHook()) {
                        if (allSuccess) {
                            EasyHookResult postHookResult = runPostHook(serverHost, hookConfig, session);
                            if (postHookResult.isSuccess()) {
                                fireDeployEvent(serverHost.getDisplayName() + " 后置钩子执行成功");
                                log.info("主机 {} 后置钩子执行成功", serverHost.getDisplayName());
                            } else {
                                fireDeployEvent("【警告】" + serverHost.getDisplayName() + " 后置钩子执行失败（不影响已上传文件）：" + postHookResult.getErrorMessage());
                                String outputTail = tailLines(postHookResult.getOutput(), 5);
                                if (!outputTail.isEmpty()) {
                                    fireDeployEvent("【警告】后置钩子输出（末尾）：\n" + outputTail);
                                }
                                log.warn("主机 {} 后置钩子执行失败: {}", serverHost.getDisplayName(), postHookResult.getErrorMessage());
                            }
                        } else {
                            fireDeployEvent("【警告】" + serverHost.getDisplayName() + " 存在上传失败的文件，已跳过后置钩子");
                            log.warn("主机 {} 存在上传失败的文件，跳过后置钩子", serverHost.getDisplayName());
                        }
                    }

                    if (hostDeploy && !hotDeployAllSuccess) {
                        fireDeployEvent(serverHost.getDisplayName() + " 热部署未全部成功，请手动重启服务。");
                        log.warn("主机 {} 热部署未全部成功", serverHost.getDisplayName());
                    } else if (hostDeploy) {
                        fireDeployEvent(serverHost.getDisplayName() + " 发布完成，热部署完成。");
                        log.info("主机 {} 发布完成，热部署完成", serverHost.getDisplayName());
                    } else {
                        fireDeployEvent(serverHost.getDisplayName() + (allSuccess ? "发布完成。" : "部分文件发布失败，请检查。"));
                        log.info("主机 {} 发布完成, 全部成功={}", serverHost.getDisplayName(), allSuccess);
                    }

                    sftp.exit();
                    channel.disconnect();
                    session.disconnect();
                    log.debug("SSH会话关闭: {}", serverHost.getDisplayName());
                } catch (JSchException e) {
                    fireDeployEvent(serverHost.getDisplayName() + " " + e.getMessage());
                    log.error("SSH连接异常: host={}", serverHost.getDisplayName(), e);
                    fireHostDeployFailedEvent(e);
                } catch (Exception e) {
                    fireDeployEvent(serverHost.getDisplayName() + " " + e.getMessage());
                    log.error("部署异常: host={}", serverHost.getDisplayName(), e);
                    fireHostDeployFailedEvent(e);
                } finally {
                    fireHostDeploySuccessEvent();
                }
            });
        }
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
            log.warn("查询主机钩子配置失败，使用默认配置: hostId={}", serverHost.getId(), e);
            return defaultConfig;
        }
    }

    /**
     * 执行前置钩子（本地执行，执行目录为本地仓库根目录）
     */
    private static EasyHookResult runPreHook(HostServerConfig serverHost, EasyHostHookConfig hookConfig) {
        String workDir = resolveLocalRepoRoot();
        fireDeployEvent(serverHost.getDisplayName() + " 开始执行前置钩子（本地）：" + hookConfig.getPreHook());
        log.info("开始执行前置钩子: host={}, command={}, workDir={}", serverHost.getDisplayName(), hookConfig.getPreHook(), workDir);
        return EasyHookExecutor.executeLocal(hookConfig.getPreHook(), workDir, hookConfig.getHookTimeoutSeconds(),
                line -> log.debug("前置钩子输出: {}", line));
    }

    /**
     * 执行后置钩子（远程SSH执行）
     */
    private static EasyHookResult runPostHook(HostServerConfig serverHost, EasyHostHookConfig hookConfig, Session session) {
        fireDeployEvent(serverHost.getDisplayName() + " 开始执行后置钩子（远程）：" + hookConfig.getPostHook());
        log.info("开始执行后置钩子: host={}, command={}", serverHost.getDisplayName(), hookConfig.getPostHook());
        return EasyHookExecutor.executeRemote(session, hookConfig.getPostHook(), hookConfig.getHookTimeoutSeconds(),
                line -> log.debug("后置钩子输出: {}", line));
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
            log.warn("获取本地仓库根目录失败", e);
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

    private static void fileBackup(String taskId, EasyDeployFile file, HostServerConfig serverHost, String remoteBackupDir, ChannelSftp sftp, Session session) throws SftpException {
        String remoteFilePath = serverHost.getBaseDir() + "/" + file.getRemoteFilePath();
        String remoteBackupPath = remoteBackupDir + "/" + file.getRemoteFilePath();
        fireDeployEvent(serverHost.getDisplayName() + " " + remoteFilePath + "-> " + remoteBackupPath);
        log.debug("备份文件: {} -> {}", remoteFilePath, remoteBackupPath);
        boolean backupSuccess = false;
        // 使用SftpUtils统一处理目录创建
        SftpUtils.ensureParentDirExists(sftp, remoteBackupPath);
        try {
            sftp.stat(remoteFilePath);
            // 文件已存在，备份到指定目录
            Channel execChannel = session.openChannel("exec");
            ChannelExec exec = (ChannelExec) execChannel;
            String command = String.format("cp -p '%s' '%s'", remoteFilePath, remoteBackupPath);
            exec.setCommand(command);
            exec.connect();
            fireDeployEvent(serverHost.getDisplayName() + " " + remoteFilePath + " 备份成功");
            log.info("备份成功: {}->{}", remoteFilePath, remoteBackupPath);
            backupSuccess = true;
        } catch (SftpException e) {
            // 文件不存在，直接上传
            fireDeployEvent(serverHost.getDisplayName() + " " + remoteFilePath + " 无需备份");
            log.debug("文件不存在，无需备份: {}", remoteFilePath);
        } catch (JSchException e) {
            fireDeployEvent(serverHost.getDisplayName() + " " + remoteFilePath + " 备份失败");
            log.error("备份失败: {}", remoteFilePath, e);
        } catch (Exception e) {
            log.error("备份异常: host={}, file={}", serverHost.getDisplayName(), remoteFilePath, e);
        }
        if (backupSuccess) {
            easyBackupManager.saveBackupFileInfo(taskId, remoteFilePath, remoteBackupPath);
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
            fireDeployEvent(serverHost.getDisplayName() + " " + file.getLocalBinaryFileAbsPath() + " 开始上传");
            log.debug("开始上传文件: {} -> {}", file.getLocalBinaryFileAbsPath(), remoteFilePath);
            sftp.put(Files.newInputStream(local.toPath()), remoteFilePath);
            fireDeployEvent(serverHost.getDisplayName() + " " + file.getLocalBinaryFileAbsPath() + " 上传成功");
            log.info("上传成功: {}", remoteFilePath);
        } else {
            fireDeployEvent(serverHost.getDisplayName() + " " + file.getLocalBinaryFileAbsPath() + " 本地文件不存在或不是文件");
            log.warn("本地文件不存在: {}", file.getLocalBinaryFileAbsPath());
            return false;
        }
        return true;
    }

    public static boolean hotLoadingAfterDeploy(HostServerConfig host, EasyDeployFile easyDeployFile, Session session) throws JSchException, IOException {
        log.debug("开始热部署: host={}, file={}", host.getDisplayName(), easyDeployFile.getRemoteFilePath());
        try {
            Channel execChannel;
            ChannelExec exec;
            execChannel = session.openChannel("exec");
            exec = (ChannelExec) execChannel;
            String command = String.format("retransform.sh %s", easyDeployFile.getRemoteFilePath());
            exec.setCommand(command);
            exec.connect();
            InputStream inputStream = exec.getInputStream();
            BufferedReader br = new BufferedReader(new InputStreamReader(inputStream, "GBK"));
            String s;
            while ((s = br.readLine()) != null) {
                log.debug("热部署输出: {}", s);
                if (s.contains("更新成功") || s.contains("还未加载进JVM，直接替换即可，无需后续操作!")) {
                    fireDeployEvent(host.getDisplayName() + " " + easyDeployFile.getRemoteFilePath() + " 热部署成功");
                    log.info("热部署成功: {}", easyDeployFile.getRemoteFilePath());
                    break;
                }
                // 如果GBK解析失败，重新使用UTF-8转码
                s = new String(s.getBytes("GBK"), StandardCharsets.UTF_8);
                log.debug("热部署输出(UTF-8): {}", s);
                if (s.contains("更新成功") || s.contains("还未加载进JVM，直接替换即可，无需后续操作!")) {
                    fireDeployEvent(host.getDisplayName() + " " + easyDeployFile.getRemoteFilePath() + " 热部署成功");
                    log.info("热部署成功: {}", easyDeployFile.getRemoteFilePath());
                    break;
                }
            }
            exec.disconnect();
            execChannel.disconnect();
            return true;
        } catch (Exception e) {
            fireDeployEvent(host.getDisplayName() + " " + easyDeployFile.getRemoteFilePath() + " 热部署失败");
            log.error("热部署失败: host={}, file={}", host.getDisplayName(), easyDeployFile.getRemoteFilePath(), e);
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

    public synchronized static void removeHostDeploySuccessListener(EasyDeployListener listener) {
        hostDeploySuccessListeners.remove(listener);
    }

    public synchronized static void fireHostDeploySuccessEvent() {
        List<EasyDeployListener> newList = new ArrayList<>(hostDeploySuccessListeners);
        for (EasyDeployListener listener : newList) {
            listener.onMessage(new EasyDeployEvent(new EasyLogMessage("")));
        }
    }

    public static void addHostDeployFailedListener(EasyDeployListener listener) {
        hostDeployFailedListeners.add(listener);
    }

    public synchronized static void removeHostDeployFailedListener(EasyDeployListener listener) {
        hostDeployFailedListeners.remove(listener);
    }

    public synchronized static void fireHostDeployFailedEvent(Exception e) {
        List<EasyDeployListener> newList = new ArrayList<>(hostDeployFailedListeners);
        for (EasyDeployListener listener : newList) {
            listener.onMessage(new EasyDeployEvent(new EasyLogMessage(e.getMessage(), false)));
        }
    }
}
