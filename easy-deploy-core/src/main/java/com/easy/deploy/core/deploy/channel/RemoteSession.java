package com.easy.deploy.core.deploy.channel;

import com.easy.deploy.core.ssh.EasySshExecResult;

/**
 * 与一台远程主机的连接会话（通道工厂产物）。
 * SFTP 实现对应一条 SSH 会话（含跳板串联），可派生多条独立操作通道；
 * Agent 实现无真实连接，关闭为空操作。
 */
public interface RemoteSession extends AutoCloseable {

    /**
     * 派生一条独立操作通道（并发工作线程各自持有）
     */
    RemoteOperations newChannel();

    /**
     * 会话级命令执行（备份 cp、热部署、钩子等）
     */
    EasySshExecResult exec(String command, long timeoutMs);

    /**
     * 关闭会话及其全部通道；SFTP 跳板场景下跳板会话一并关闭
     */
    @Override
    void close();
}
