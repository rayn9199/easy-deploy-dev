package com.easy.deploy.core.deploy.channel.sftp;

import com.easy.deploy.core.deploy.channel.RemoteOperations;
import com.easy.deploy.core.deploy.channel.RemoteSession;
import com.easy.deploy.core.ssh.EasySshClient;
import com.easy.deploy.core.ssh.EasySshExecResult;
import com.jcraft.jsch.Session;

/**
 * SFTP 远程会话：持有一条 SSH 会话（可能经跳板串联），可派生多条独立 SFTP 通道
 */
public class SftpRemoteSession implements RemoteSession {

    private final EasySshClient sshClient;
    private final Session session;

    public SftpRemoteSession(EasySshClient sshClient, Session session) {
        this.sshClient = sshClient;
        this.session = session;
    }

    @Override
    public RemoteOperations newChannel() {
        return new SftpRemoteOperations(sshClient, session, sshClient.openSftp(session));
    }

    @Override
    public EasySshExecResult exec(String command, long timeoutMs) {
        return sshClient.exec(session, command, timeoutMs);
    }

    @Override
    public void close() {
        sshClient.closeQuietly(session);
    }
}
