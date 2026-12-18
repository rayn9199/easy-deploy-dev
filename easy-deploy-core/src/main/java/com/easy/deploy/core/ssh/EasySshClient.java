package com.easy.deploy.core.ssh;

import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.easy.deploy.core.reader.security.RSAUtils;
import com.easy.deploy.core.util.AppPaths;
import com.jcraft.jsch.ChannelExec;
import com.jcraft.jsch.ChannelSftp;
import com.jcraft.jsch.JSch;
import com.jcraft.jsch.JSchAlgoNegoFailException;
import com.jcraft.jsch.JSchException;
import com.jcraft.jsch.Session;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.File;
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

    /** known_hosts 文件名（数据目录下，桌面端与 MCP 共享） */
    public static final String KNOWN_HOSTS_FILE_NAME = ".easy-deploy-known_hosts";

    /**
     * 未知主机密钥信任回调：默认拒绝（MCP 端无交互）；
     * 桌面端启动时注册弹窗确认实现（TOFU）
     */
    private static volatile HostKeyTrustCallback unknownHostKeyCallback;

    private static final ThreadLocal<Boolean> KNOWN_HOSTS_ONLY = new ThreadLocal<>();

    /** A network tool must never initiate a desktop prompt to trust an unknown SSH host. */
    public static <T> T withKnownHostsOnly(java.util.concurrent.Callable<T> action) throws Exception {
        Boolean previous = KNOWN_HOSTS_ONLY.get();
        KNOWN_HOSTS_ONLY.set(true);
        try {
            return action.call();
        } finally {
            if (previous == null) KNOWN_HOSTS_ONLY.remove();
            else KNOWN_HOSTS_ONLY.set(previous);
        }
    }

    public static void setUnknownHostKeyCallback(HostKeyTrustCallback callback) {
        unknownHostKeyCallback = callback;
    }

    /** 默认连接超时（毫秒） */
    private int connectTimeoutMs = 10000;

    /**
     * 建立 SSH 会话
     * 支持密码与私钥两种认证（HostServerConfig.authType）；
     * 密钥/口令按约定先尝试解密（RSAUtils/CredentialCipher），解密失败按明文处理（兼容未加密配置）。
     * 主机密钥经 known_hosts 校验（TOFU），不再使用 StrictHostKeyChecking=no。
     * 配置了跳板（堡垒机）时经 direct-tcpip 通道串联建立会话（ProxyJump 语义），
     * 跳板与目标机分别独立认证、独立做主机密钥校验。
     */
    public Session openSession(HostServerConfig host) {
        if (host.hasJumpConfig()) {
            return openViaJump(host);
        }
        return openDirect(host, false);
    }

    /**
     * 直连建立会话
     */
    private Session openDirect(HostServerConfig host, boolean jumpHost) {
        try {
            JSch jsch = new JSch();
            Session session = jsch.getSession(host.getUsername(), host.getIp(),
                    Integer.parseInt(host.getPort()));
            EasyKnownHosts knownHosts = configure(jsch, session, host);
            connectChecked(session, host, knownHosts, jumpHost);
            return session;
        } catch (EasySshException e) {
            throw e;
        } catch (JSchException e) {
            throw new EasySshException(Messages.get("ssh.connectFailed",
                    host.getIp(), host.getPort(), e.getMessage()), e);
        } catch (NumberFormatException e) {
            throw new EasySshException(Messages.get("ssh.invalidPort", host.getPort()), e);
        } catch (java.io.IOException e) {
            throw new EasySshException(Messages.get("ssh.knownHostsInitFailed", e.getMessage()), e);
        }
    }

    /**
     * 经跳板（堡垒机）建立会话：先直连跳板，再开 direct-tcpip 通道串联目标会话；
     * 失败时回收跳板会话
     */
    private Session openViaJump(HostServerConfig host) {
        Session jumpSession = null;
        try {
            HostServerConfig jumpConfig = buildJumpConfig(host);
            jumpSession = openDirect(jumpConfig, true);

            JSch jsch = new JSch();
            int targetPort = Integer.parseInt(host.getPort());
            com.jcraft.jsch.JumpLinkedSession session =
                    new com.jcraft.jsch.JumpLinkedSession(jsch, host.getUsername(), host.getIp(), targetPort);
            session.setJumpSession(jumpSession);
            session.setSocketFactory(new DirectTcpipSocketFactory(jumpSession, connectTimeoutMs));
            EasyKnownHosts knownHosts = configure(jsch, session, host);
            connectChecked(session, host, knownHosts, false);
            return session;
        } catch (EasySshException | JSchException | NumberFormatException | java.io.IOException e) {
            if (jumpSession != null && jumpSession.isConnected()) {
                try {
                    jumpSession.disconnect();
                } catch (Exception ignored) {
                    // 跳板回收失败不影响异常抛出
                }
            }
            if (e instanceof EasySshException) {
                throw (EasySshException) e;
            }
            if (e instanceof NumberFormatException) {
                throw new EasySshException(Messages.get("ssh.invalidPort", host.getPort()), e);
            }
            if (e instanceof java.io.IOException) {
                throw new EasySshException(Messages.get("ssh.knownHostsInitFailed", e.getMessage()), e);
            }
            throw new EasySshException(Messages.get("ssh.jumpConnectFailed",
                    host.getJumpHost(), host.getIp(), host.getPort(), e.getMessage()), e);
        }
    }

    /**
     * 由目标主机的跳板字段构造跳板连接配置（认证方式独立）
     */
    private HostServerConfig buildJumpConfig(HostServerConfig host) {
        HostServerConfig jump = new HostServerConfig();
        jump.setIp(host.getJumpHost());
        String port = host.getJumpPort();
        jump.setPort(port == null || port.isBlank() ? "22" : port);
        jump.setUsername(host.getJumpUsername());
        jump.setAuthType(host.getJumpAuthType());
        jump.setAllowLegacyRsaHostKey(host.isJumpAllowLegacyRsaHostKey());
        jump.setPassword(host.getJumpPassword());
        jump.setPrivateKeyPath(host.getJumpPrivateKeyPath());
        jump.setPassphrase(host.getJumpPassphrase());
        jump.setDisplayName(host.getJumpHost());
        return jump;
    }

    /**
     * 配置会话的认证与主机密钥校验（直连与跳板共用），返回已挂载的 EasyKnownHosts
     */
    private EasyKnownHosts configure(JSch jsch, Session session, HostServerConfig host)
            throws JSchException, java.io.IOException {
        File knownHostsFile = prepareKnownHostsFile();
        jsch.setKnownHosts(knownHostsFile.getAbsolutePath());
        if (host.isKeyAuth()) {
            String passphrase = decryptPassword(host.getPassphrase());
            if (passphrase == null || passphrase.isEmpty()) {
                jsch.addIdentity(host.getPrivateKeyPath());
            } else {
                jsch.addIdentity(host.getPrivateKeyPath(), passphrase);
            }
        }
        if (!host.isKeyAuth()) {
            session.setPassword(decryptPassword(host.getPassword()));
        }
        EasyKnownHosts knownHosts = new EasyKnownHosts(jsch.getHostKeyRepository(),
                Boolean.TRUE.equals(KNOWN_HOSTS_ONLY.get()) ? null : unknownHostKeyCallback);
        session.setHostKeyRepository(knownHosts);
        Properties config = new Properties();
        config.put("StrictHostKeyChecking", "yes");
        if (host.isAllowLegacyRsaHostKey()) {
            // Only this hop's host signature negotiation changes. Never relax user authentication.
            String algorithms = session.getConfig("server_host_key");
            if (!java.util.Arrays.asList(algorithms.split(",")).contains("ssh-rsa")) {
                config.put("server_host_key", algorithms + ",ssh-rsa");
            }
            // A cached RSA key must not promote SHA-1 above a modern alternative.
            config.put("prefer_known_host_key_types", "no");
        }
        session.setConfig(config);
        return knownHosts;
    }

    /**
     * 连接并将主机密钥相关异常映射为可理解的信息
     */
    private void connectChecked(Session session, HostServerConfig host, EasyKnownHosts knownHosts, boolean jumpHost)
            throws JSchException {
        try {
            session.connect(connectTimeoutMs);
        } catch (JSchAlgoNegoFailException e) {
            if (!"server_host_key".equals(e.getAlgorithmName())) {
                throw e;
            }
            log.warn(Messages.log("ssh.log.hostKeyNegotiation"), host.getIp(), host.getPort(), e.getMessage());
            throw new HostKeyNegotiationException(host, jumpHost, e);
        } catch (JSchException e) {
            if (knownHosts.isRejected()) {
                throw new EasySshException(Messages.get("ssh.hostKeyRejected",
                        host.getIp(), host.getPort()), e);
            }
            if (e.getMessage() != null && e.getMessage().contains("HostKey has been changed")) {
                throw new EasySshException(Messages.get("ssh.hostKeyChanged",
                        host.getIp(), AppPaths.resolve(KNOWN_HOSTS_FILE_NAME).getAbsolutePath()), e);
            }
            throw e;
        }
    }

    /**
     * 确保 known_hosts 文件存在（JSch 要求文件已存在才能追加新主机）
     */
    private static File prepareKnownHostsFile() throws java.io.IOException {
        File file = AppPaths.resolve(KNOWN_HOSTS_FILE_NAME);
        if (!file.exists()) {
            File parent = file.getParentFile();
            if (parent != null) {
                parent.mkdirs();
            }
            file.createNewFile();
        }
        return file;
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
            return new EasySshExecResult(exitCode, stdout.toByteArray(), stderr.toByteArray());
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
