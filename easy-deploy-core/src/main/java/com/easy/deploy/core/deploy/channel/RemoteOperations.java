package com.easy.deploy.core.deploy.channel;

import com.easy.deploy.core.ssh.EasySshExecResult;

import java.io.InputStream;
import java.nio.file.Path;
import java.util.List;

/**
 * 远程操作通道（部署/备份/回滚/读取的统一抽象）。
 * SFTP 实现基于 JSch SFTP 通道；Agent 实现基于 relay 任务队列。
 * 每个实例代表一条独立通道：SFTP 下是单条 SFTP 通道（JSch 通道非线程安全，
 * 并发场景每个工作线程一条），Agent 下是轻量无状态句柄。
 */
public interface RemoteOperations extends AutoCloseable {

    /**
     * 获取远程文件属性；路径不存在返回 exists=false 的结果，不抛异常
     */
    RemoteFileStat stat(String path);

    /**
     * Scoped operations only. Check existing components without following links,
     * returning false for absent targets. The caller supplies a literal absolute
     * path. This cannot prevent concurrent changes by another remote user.
     */
    default boolean verifyPath(String path, boolean directory) {
        throw new RemoteChannelException("Remote path verification unsupported");
    }

    /**
     * 递归创建远程目录（并发安全：目录已被他人建好不报错）
     */
    void mkdirs(String dirPath);

    /**
     * 确保文件的父目录存在（等价 mkdirs(parent(path))）
     */
    void ensureParentDir(String filePath);

    /**
     * 上传本地文件到远程路径（调用方保证父目录已创建）
     */
    void upload(Path localFile, String remotePath);

    /**
     * 打开远程文件读取流（用于增量检测的 MD5 回退与远程文件读取）；调用方负责关闭
     */
    InputStream read(String remotePath);

    /**
     * 列目录（不含 "." 与 ".."）
     */
    List<RemoteDirEntry> list(String path);

    /**
     * 执行远程命令（SFTP 通道下走 SSH exec；Agent 通道下由 agent 在白名单内执行）。
     * 返回原始字节结果，异编码输出由调用方自行解码。
     */
    EasySshExecResult exec(String command, long timeoutMs);

    /**
     * 关闭本通道（不等同于关闭所属会话）
     */
    @Override
    void close();
}
