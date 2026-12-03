package com.easy.deploy.core.ssh;

import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.easy.deploy.core.reader.security.RSAUtils;
import com.jcraft.jsch.ChannelExec;
import com.jcraft.jsch.ChannelSftp;
import com.jcraft.jsch.JSch;
import com.jcraft.jsch.JSchException;
import com.jcraft.jsch.Session;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

/**
 * 统一 SSH 客户端（JSch）
 * 负责会话建立、SFTP 通道打开、远程命令执行（带超时控制，stdout/stderr 全量捕获）。
 * 桌面端与 MCP Server 共用，避免各处重复实现 JSch 调用。
 */
@Service
public class EasySshClient {

    private static final Logger log = LoggerFactory.getLogger(EasySshClient.class);

    /** 默认连接超时（毫秒） */
    private int connectTimeoutMs = 10000;

    /**
     * 建立 SSH 会话
     * 密码按约定先尝试解密（RSAUtils/CredentialCipher），解密失败按明文处理（兼容未加密配置）
     */
    public Session openSession(HostServerConfig host) {
        try {
            JSch jsch = new JSch();
            Session session = jsch.getSession(host.getUsername(), host.getIp(),
                    Integer.parseInt(host.getPort()));
            session.setPassword(decryptPassword(host.getPassword()));
            Properties config = new Properties();
            config.put("StrictHostKeyChecking", "no");
            session.setConfig(config);
            session.connect(connectTimeoutMs);
            return session;
        } catch (JSchException e) {
            throw new EasySshException(Messages.get("ssh.connectFailed",
                    host.getIp(), host.getPort(), e.getMessage()), e);
        } catch (NumberFormatException e) {
            throw new EasySshException(Messages.get("ssh.invalidPort", host.getPort()), e);
        }
    }

    /**
     * 打开 SFTP 通道
     */
    public ChannelSftp openSftp(Session session) {
        try {
            ChannelSftp sftp = (ChannelSftp) session.openChannel("sftp");
            sftp.connect(connectTimeoutMs);
            return sftp;
        } catch (JSchException e) {
            throw new EasySshException(Messages.get("ssh.sftpOpenFailed", e.getMessage()), e);
        }
    }

    /**
     * 执行远程命令，带超时控制
     * stdout/stderr 通过内存流捕获，避免管道缓冲打满导致死锁
     *
     * @param session  SSH 会话
     * @param command  命令（调用方负责参数转义，见 escapeShellArg）
     * @param timeoutMs 超时毫秒数，超时后强制断开并抛异常
     */
    public EasySshExecResult exec(Session session, String command, long timeoutMs) {
        ChannelExec exec = null;
        try {
            exec = (ChannelExec) session.openChannel("exec");
            exec.setCommand(command);
            ByteArrayOutputStream stdout = new ByteArrayOutputStream();
            ByteArrayOutputStream stderr = new ByteArrayOutputStream();
            exec.setOutputStream(stdout);
            exec.setErrStream(stderr);
            exec.connect(connectTimeoutMs);

            long deadline = System.currentTimeMillis() + timeoutMs;
            while (!exec.isClosed()) {
                if (System.currentTimeMillis() > deadline) {
                    throw new EasySshException(Messages.get("ssh.commandTimeout", timeoutMs, command));
                }
                Thread.sleep(50);
            }
            int exitCode = exec.getExitStatus();
            return new EasySshExecResult(exitCode,
                    stdout.toString(StandardCharsets.UTF_8),
                    stderr.toString(StandardCharsets.UTF_8));
        } catch (EasySshException e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new EasySshException(Messages.get("ssh.commandInterrupted", command), e);
        } catch (JSchException e) {
            throw new EasySshException(Messages.get("ssh.commandFailed", command, e.getMessage()), e);
        } finally {
            if (exec != null && exec.isConnected()) {
                exec.disconnect();
            }
        }
    }

    /**
     * 安静关闭 SFTP 通道
     */
    public void closeQuietly(ChannelSftp sftp) {
        try {
            if (sftp != null && sftp.isConnected()) {
                sftp.disconnect();
            }
        } catch (Exception e) {
            log.debug(Messages.log("ssh.log.sftpCloseError"), e.getMessage());
        }
    }

    /**
     * 安静关闭会话
     */
    public void closeQuietly(Session session) {
        try {
            if (session != null && session.isConnected()) {
                session.disconnect();
            }
        } catch (Exception e) {
            log.debug(Messages.log("ssh.log.sessionCloseError"), e.getMessage());
        }
    }

    /**
     * Shell 参数转义（单引号包裹，内部单引号转义），防止命令注入
     */
    public static String escapeShellArg(String arg) {
        if (arg == null) {
            return "''";
        }
        return "'" + arg.replace("'", "'\"'\"'") + "'";
    }

    /**
     * 解密服务器密码；密码以密文存储（RSAUtils门面，新旧格式自动识别），解密失败按明文兼容
     */
    @SuppressWarnings("deprecation")
    private String decryptPassword(String password) {
        if (password == null || password.isEmpty()) {
            return password;
        }
        try {
            return RSAUtils.decrypt(password);
        } catch (Exception e) {
            log.warn(Messages.log("ssh.log.decryptFailed"));
            return password;
        }
    }

    public int getConnectTimeoutMs() {
        return connectTimeoutMs;
    }

    public void setConnectTimeoutMs(int connectTimeoutMs) {
        this.connectTimeoutMs = connectTimeoutMs;
    }
}
