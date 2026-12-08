package com.easy.deploy.core.deploy.incremental;

import com.easy.deploy.core.deploy.channel.RemoteFileStat;
import com.easy.deploy.core.deploy.channel.RemoteOperations;
import com.easy.deploy.core.deploy.channel.RemoteSession;
import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.core.deploy.bean.EasyDeployFile;
import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.easy.deploy.core.ssh.EasySshClient;
import com.easy.deploy.core.ssh.EasySshExecResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;
import java.security.MessageDigest;

/**
 * 增量同步变更检测器
 * 上传前与远程文件对比，只上传有变化的文件
 *
 * 对比策略：
 * 1. 远程文件不存在 -> 新增
 * 2. 文件大小不同 -> 变更
 * 3. 大小相同且不超过50MB -> 比较MD5（远程优先使用md5sum命令，失败则读取内容后本地计算）
 * 4. 大小相同且超过50MB -> 只按大小+mtime判断（避免大文件MD5的性能开销）
 *
 * 远程操作经 RemoteOperations 通道抽象（SFTP 或 Agent），与本类无耦合。
 */
public class EasyFileChangeDetector {

    private static final Logger log = LoggerFactory.getLogger(EasyFileChangeDetector.class);

    /**
     * 大文件阈值（50MB），超过该大小的文件只按大小+mtime判断，不计算MD5
     */
    private static final long MD5_MAX_FILE_SIZE = 50L * 1024 * 1024;

    /**
     * mtime容差（秒），远程mtime精度为秒，允许1秒误差
     */
    private static final long MTIME_TOLERANCE_SECONDS = 1;

    /**
     * 远程命令执行超时（毫秒）
     */
    private static final int EXEC_TIMEOUT_MS = 30000;

    /**
     * 检测待发布文件相对远程的变更情况
     *
     * @param ops     远程操作通道（用于读取远程文件属性与执行md5sum）
     * @param host    目标主机配置
     * @param files   待发布文件列表
     * @return 变更检测结果（新增/变更/跳过三类清单）
     */
    public EasyChangeSummary detect(RemoteOperations ops, HostServerConfig host, java.util.List<EasyDeployFile> files) {
        EasyChangeSummary summary = new EasyChangeSummary();
        for (EasyDeployFile file : files) {
            try {
                classify(ops, host, file, summary);
            } catch (Exception e) {
                // 检测异常时按变更处理，保证文件一定会被上传，不丢失发布内容
                log.warn(Messages.log("sync.log.detectError"), file.getRemoteFilePath(), e);
                summary.getChangedFiles().add(file);
            }
        }
        log.info(Messages.log("sync.log.detectDone"), summary.summaryText());
        return summary;
    }

    /**
     * 并行检测：将文件分片，每个工作线程使用独立的操作通道（SFTP通道非线程安全，
     * Agent通道无状态可共享）。结果按片合并，三类清单保持完整。
     *
     * @param session     远程会话（可派生多条独立通道）
     * @param host        目标主机配置
     * @param files       待发布文件列表
     * @param parallelism 并发度（<=1 时退化为串行）
     */
    public EasyChangeSummary detect(RemoteSession session, HostServerConfig host,
                                    java.util.List<EasyDeployFile> files, int parallelism) {
        int workers = Math.min(Math.max(1, parallelism), Math.max(1, files.size()));
        if (workers <= 1) {
            RemoteOperations ops = session.newChannel();
            try {
                return detect(ops, host, files);
            } finally {
                ops.close();
            }
        }
        java.util.List<java.util.List<EasyDeployFile>> partitions = new java.util.ArrayList<>();
        for (int i = 0; i < workers; i++) {
            partitions.add(new java.util.ArrayList<>());
        }
        for (int i = 0; i < files.size(); i++) {
            partitions.get(i % workers).add(files.get(i));
        }
        java.util.List<java.util.concurrent.Future<EasyChangeSummary>> futures = new java.util.ArrayList<>();
        java.util.concurrent.ExecutorService executor = java.util.concurrent.Executors.newFixedThreadPool(workers, runnable -> {
            Thread thread = new Thread(runnable, "easy-detect-worker");
            thread.setDaemon(true);
            return thread;
        });
        try {
            for (java.util.List<EasyDeployFile> partition : partitions) {
                futures.add(executor.submit(() -> {
                    RemoteOperations workerOps = session.newChannel();
                    try {
                        return detect(workerOps, host, partition);
                    } finally {
                        workerOps.close();
                    }
                }));
            }
            EasyChangeSummary merged = new EasyChangeSummary();
            for (java.util.concurrent.Future<EasyChangeSummary> future : futures) {
                try {
                    EasyChangeSummary part = future.get();
                    merged.getAddedFiles().addAll(part.getAddedFiles());
                    merged.getChangedFiles().addAll(part.getChangedFiles());
                    merged.getSkippedFiles().addAll(part.getSkippedFiles());
                } catch (Exception e) {
                    // 某个分片失败时整片按变更处理，保证文件一定会被上传
                    log.warn(Messages.log("sync.log.detectError"), "-", e);
                    merged.getChangedFiles().addAll(partitions.get(futures.indexOf(future)));
                }
            }
            log.info(Messages.log("sync.log.detectDone"), merged.summaryText());
            return merged;
        } finally {
            executor.shutdown();
        }
    }

    /**
     * 对单个文件进行分类
     */
    private void classify(RemoteOperations ops, HostServerConfig host,
                          EasyDeployFile file, EasyChangeSummary summary) {
        String remoteFilePath = host.getBaseDir() + "/" + file.getRemoteFilePath();
        File localFile = new File(file.getLocalBinaryFileAbsPath());
        if (!localFile.isFile()) {
            // 本地文件缺失，交由后续上传逻辑处理（原有行为：打印本地文件不存在）
            summary.getChangedFiles().add(file);
            return;
        }

        RemoteFileStat remoteStat = ops.stat(remoteFilePath);
        if (!remoteStat.exists()) {
            summary.getAddedFiles().add(file);
            log.debug(Messages.log("sync.log.remoteMissing"), remoteFilePath);
            return;
        }

        long localSize = localFile.length();
        long remoteSize = remoteStat.getSize();
        if (localSize != remoteSize) {
            summary.getChangedFiles().add(file);
            log.debug(Messages.log("sync.log.sizeDiffers"), localSize, remoteSize, remoteFilePath);
            return;
        }

        long localMtimeSeconds = resolveLocalMtimeSeconds(file, localFile);
        long remoteMtimeSeconds = remoteStat.getMtimeSeconds();
        if (localSize > MD5_MAX_FILE_SIZE) {
            // 大文件只按大小+mtime判断：本地mtime较新则认为有变化
            if (localMtimeSeconds > remoteMtimeSeconds + MTIME_TOLERANCE_SECONDS) {
                summary.getChangedFiles().add(file);
            } else {
                summary.getSkippedFiles().add(file);
            }
            log.debug(Messages.log("sync.log.largeFile"),
                    localMtimeSeconds, remoteMtimeSeconds,
                    Messages.log(localMtimeSeconds > remoteMtimeSeconds + MTIME_TOLERANCE_SECONDS
                            ? "sync.log.resultChanged" : "sync.log.resultSkipped"));
            return;
        }

        // 大小相同且非大文件：mtime也一致时仍用MD5做最终确认，保证可靠性
        String localMd5 = md5OfLocalFile(localFile);
        if (localMd5 == null) {
            // 本地MD5计算失败，退化为mtime判断
            markByMtime(file, summary, localMtimeSeconds, remoteMtimeSeconds);
            return;
        }
        String remoteMd5 = md5OfRemoteFile(ops, remoteFilePath);
        if (remoteMd5 == null) {
            // 远程MD5获取失败，退化为mtime判断
            markByMtime(file, summary, localMtimeSeconds, remoteMtimeSeconds);
            return;
        }
        if (localMd5.equalsIgnoreCase(remoteMd5)) {
            summary.getSkippedFiles().add(file);
            log.debug(Messages.log("sync.log.md5Same"), remoteFilePath);
        } else {
            summary.getChangedFiles().add(file);
            log.debug(Messages.log("sync.log.md5Differs"), remoteFilePath);
        }
    }

    /**
     * 按mtime进行最终归类（MD5不可用时的退化策略）
     */
    private void markByMtime(EasyDeployFile file, EasyChangeSummary summary,
                             long localMtimeSeconds, long remoteMtimeSeconds) {
        if (localMtimeSeconds > remoteMtimeSeconds + MTIME_TOLERANCE_SECONDS) {
            summary.getChangedFiles().add(file);
        } else {
            summary.getSkippedFiles().add(file);
        }
    }

    /**
     * 获取本地文件mtime（秒），优先使用发布文件自带的mtime
     */
    private long resolveLocalMtimeSeconds(EasyDeployFile file, File localFile) {
        long localMtime = file.getLocalBinaryLastModifyTime() > 0
                ? file.getLocalBinaryLastModifyTime() : localFile.lastModified();
        return localMtime / 1000;
    }

    /**
     * 计算本地文件MD5
     */
    private String md5OfLocalFile(File file) {
        try (InputStream in = Files.newInputStream(file.toPath())) {
            return md5OfStream(in);
        } catch (Exception e) {
            log.warn(Messages.log("sync.log.localMd5Failed"), file.getAbsolutePath(), e);
            return null;
        }
    }

    /**
     * 计算远程文件MD5：优先执行md5sum命令，失败则读取远程内容后本地计算
     */
    private String md5OfRemoteFile(RemoteOperations ops, String remoteFilePath) {
        String md5 = md5OfRemoteByExec(ops, remoteFilePath);
        if (md5 != null) {
            return md5;
        }
        // md5sum不可用（如远程为受限shell），读取远程内容后本地计算
        try (InputStream in = ops.read(remoteFilePath)) {
            return md5OfStream(in);
        } catch (Exception e) {
            log.warn(Messages.log("sync.log.sftpMd5Failed"), remoteFilePath, e);
            return null;
        }
    }

    /**
     * 通过远程通道执行md5sum获取远程文件MD5
     */
    private String md5OfRemoteByExec(RemoteOperations ops, String remoteFilePath) {
        try {
            EasySshExecResult result = ops.exec(
                    "md5sum " + EasySshClient.escapeShellArg(remoteFilePath), EXEC_TIMEOUT_MS);
            if (result.getExitCode() == 0) {
                String output = result.getStdout().trim();
                // md5sum输出格式：<hash>  <path>
                if (!output.isEmpty()) {
                    String md5 = output.split("\\s+")[0];
                    if (md5.matches("[0-9a-fA-F]{32}")) {
                        return md5;
                    }
                }
            }
            log.debug(Messages.log("sync.log.md5sumNoResult"), remoteFilePath, result.getExitCode());
            return null;
        } catch (Exception e) {
            log.debug(Messages.log("sync.log.md5sumFailed"), remoteFilePath, e);
            return null;
        }
    }

    /**
     * 计算输入流的MD5
     */
    private String md5OfStream(InputStream in) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("MD5");
        byte[] buffer = new byte[8192];
        int len;
        while ((len = in.read(buffer)) != -1) {
            digest.update(buffer, 0, len);
        }
        byte[] md5Bytes = digest.digest();
        StringBuilder sb = new StringBuilder();
        for (byte b : md5Bytes) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }
}
