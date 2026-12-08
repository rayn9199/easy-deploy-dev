package com.easy.deploy.core.deploy.channel.agent;

import com.easy.deploy.core.deploy.channel.RemoteOperations;
import com.easy.deploy.core.deploy.channel.RemoteSession;
import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.easy.deploy.core.reader.security.RSAUtils;
import com.easy.deploy.core.ssh.EasySshExecResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Agent 远程会话：无真实连接（relay 为无状态 HTTP 队列），
 * 每次 newChannel 返回一个轻量无状态操作句柄。
 */
public class AgentRemoteSession implements RemoteSession {

    private static final Logger log = LoggerFactory.getLogger(AgentRemoteSession.class);

    private final RelayClient relayClient;
    private final String relayUrl;
    private final String agentId;
    private final String token;
    private final long resultTimeoutMs;

    public AgentRemoteSession(RelayClient relayClient, HostServerConfig host, long resultTimeoutMs) {
        this.relayClient = relayClient;
        this.relayUrl = host.getAgentRelayUrl();
        this.agentId = host.getAgentId();
        this.token = decrypt(host.getAgentToken());
        this.resultTimeoutMs = resultTimeoutMs;
    }

    @Override
    public RemoteOperations newChannel() {
        return new AgentRemoteOperations(relayClient, relayUrl, agentId, token, resultTimeoutMs);
    }

    @Override
    public EasySshExecResult exec(String command, long timeoutMs) {
        return newChannel().exec(command, timeoutMs);
    }

    @Override
    public void close() {
        // relay 无真实连接，无需关闭
    }

    /**
     * 解密 agent token；密文存储（RSAUtils门面，新旧格式自动识别），解密失败按明文兼容
     */
    @SuppressWarnings("deprecation")
    private static String decrypt(String secret) {
        if (secret == null || secret.isEmpty()) {
            return secret;
        }
        try {
            return RSAUtils.decrypt(secret);
        } catch (Exception e) {
            log.warn(Messages.log("ssh.log.decryptFailed"));
            return secret;
        }
    }
}
