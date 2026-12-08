package com.easy.deploy.core.deploy.channel;

import com.easy.deploy.config.DeployProperties;
import com.easy.deploy.core.deploy.channel.agent.AgentRemoteSession;
import com.easy.deploy.core.deploy.channel.agent.RelayClient;
import com.easy.deploy.core.deploy.channel.sftp.SftpRemoteSession;
import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.easy.deploy.core.ssh.EasySshClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * 远程通道工厂：按主机的 channelType 选择 SFTP（直连/跳板）或 Agent 通道。
 * 桌面端与 MCP 共用的唯一通道入口。
 */
@Service
public class RemoteSessionFactory {

    private final EasySshClient sshClient;

    private DeployProperties deployProperties;

    public RemoteSessionFactory(EasySshClient sshClient) {
        this.sshClient = sshClient;
    }

    @Autowired(required = false)
    public void setDeployProperties(DeployProperties deployProperties) {
        this.deployProperties = deployProperties;
    }

    /**
     * 建立与目标主机的通道会话。
     * channelType=sftp：直连或经跳板（ProxyJump）；
     * channelType=agent：经 relay 任务队列（agent 拉取模式）。
     */
    public RemoteSession open(HostServerConfig host) {
        if (host.isAgentChannel()) {
            long resultTimeoutMs = agentResultTimeoutSeconds() * 1000L;
            return new AgentRemoteSession(new RelayClient(), host, resultTimeoutMs);
        }
        return new SftpRemoteSession(sshClient, sshClient.openSession(host));
    }

    private int agentResultTimeoutSeconds() {
        return deployProperties != null ? Math.max(1, deployProperties.getAgentResultTimeoutSeconds()) : 120;
    }

    /**
     * 测试 agent 通道连通性：relay 可达 + token 正确 + 目标 agent 心跳在线
     */
    public String testAgentChannel(HostServerConfig host) {
        RelayClient client = new RelayClient();
        String token = decryptAgentToken(host.getAgentToken());
        if (!client.ping(host.getAgentRelayUrl(), token)) {
            return Messages.get("channel.agentPingFailed");
        }
        java.util.Map<String, Long> agents = client.agents(host.getAgentRelayUrl(), token);
        Long lastSeen = agents.get(host.getAgentId());
        if (lastSeen == null) {
            return Messages.get("channel.agentOffline", host.getAgentId());
        }
        long staleMs = System.currentTimeMillis() - lastSeen;
        if (staleMs > 120000) {
            return Messages.get("channel.agentStale", host.getAgentId(), staleMs / 1000);
        }
        return null;
    }

    @SuppressWarnings("deprecation")
    private static String decryptAgentToken(String token) {
        if (token == null || token.isEmpty()) {
            return token;
        }
        try {
            return com.easy.deploy.core.reader.security.RSAUtils.decrypt(token);
        } catch (Exception e) {
            return token;
        }
    }
}
