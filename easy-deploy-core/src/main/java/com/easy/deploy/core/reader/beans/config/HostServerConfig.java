package com.easy.deploy.core.reader.beans.config;

import java.util.Objects;

public class HostServerConfig {

    /** 密码认证 */
    public static final String AUTH_TYPE_PASSWORD = "password";
    /** SSH 私钥认证 */
    public static final String AUTH_TYPE_KEY = "key";
    /** SFTP 通道（直连或经跳板） */
    public static final String CHANNEL_TYPE_SFTP = "sftp";
    /** Agent 拉取通道（relay 任务队列） */
    public static final String CHANNEL_TYPE_AGENT = "agent";

    private String env;
    private String ip;
    private String port;
    private String displayName;
    private String username;
    private String password;
    private String baseDir;
    private String backupDir;
    private int id;
    /** 认证方式：password / key，缺省按 password */
    private String authType;
    /** 私钥文件路径（authType=key 时使用） */
    private String privateKeyPath;
    /** 私钥口令（密文存储，可空） */
    private String passphrase;
    /** 部署通道：sftp / agent，缺省按 sftp */
    private String channelType;
    // Explicit per-hop opt-ins for SSH host signatures, independent of user authentication.
    private boolean allowLegacyRsaHostKey;
    private boolean jumpAllowLegacyRsaHostKey;
    /** 跳板（堡垒机）地址，为空表示直连 */
    private String jumpHost;
    /** 跳板端口（SSH，通常22） */
    private String jumpPort;
    /** 跳板登录用户名 */
    private String jumpUsername;
    /** 跳板认证方式：password / key，缺省按 password */
    private String jumpAuthType;
    /** 跳板密码（密文存储） */
    private String jumpPassword;
    /** 跳板私钥文件路径（jumpAuthType=key 时使用） */
    private String jumpPrivateKeyPath;
    /** 跳板私钥口令（密文存储，可空） */
    private String jumpPassphrase;
    /** agent 通道：relay 服务地址（http://host:port） */
    private String agentRelayUrl;
    /** agent 通道：目标 agent 标识（agent 侧配置的唯一 ID） */
    private String agentId;
    /** agent 通道：relay 预共享令牌（密文存储） */
    private String agentToken;

    public boolean isAllowLegacyRsaHostKey() {
        return allowLegacyRsaHostKey;
    }

    public void setAllowLegacyRsaHostKey(boolean allow) {
        this.allowLegacyRsaHostKey = allow;
    }

    public boolean isJumpAllowLegacyRsaHostKey() {
        return jumpAllowLegacyRsaHostKey;
    }

    public void setJumpAllowLegacyRsaHostKey(boolean allow) {
        this.jumpAllowLegacyRsaHostKey = allow;
    }

    public boolean isKeyAuth() {
        return AUTH_TYPE_KEY.equals(authType);
    }

    /** 部署通道是否为 agent 拉取模式 */
    public boolean isAgentChannel() {
        return CHANNEL_TYPE_AGENT.equals(channelType);
    }

    /** 部署通道（缺省按 sftp，兼容旧数据） */
    public String getChannelType() {
        return (channelType == null || channelType.isEmpty()) ? CHANNEL_TYPE_SFTP : channelType;
    }

    /** 是否配置了跳板（堡垒机） */
    public boolean hasJumpConfig() {
        return jumpHost != null && !jumpHost.isBlank();
    }

    public String getEnv() {
        return env;
    }

    public void setEnv(String env) {
        this.env = env;
    }

    public String getIp() {
        return ip;
    }

    public void setIp(String ip) {
        this.ip = ip;
    }

    public String getPort() {
        return port;
    }

    public void setPort(String port) {
        this.port = port;
    }

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }

    public String getBaseDir() {
        return baseDir;
    }

    public void setBaseDir(String baseDir) {
        this.baseDir = baseDir;
    }

    public String getBackupDir() {
        return backupDir;
    }

    public void setBackupDir(String backupDir) {
        this.backupDir = backupDir;
    }

    public int getId() {
        return id;
    }

    public void setId(int id) {
        this.id = id;
    }

    public String getAuthType() {
        return authType;
    }

    public void setAuthType(String authType) {
        this.authType = authType;
    }

    public String getPrivateKeyPath() {
        return privateKeyPath;
    }

    public void setPrivateKeyPath(String privateKeyPath) {
        this.privateKeyPath = privateKeyPath;
    }

    public String getPassphrase() {
        return passphrase;
    }

    public void setPassphrase(String passphrase) {
        this.passphrase = passphrase;
    }

    public void setChannelType(String channelType) {
        this.channelType = channelType;
    }

    public String getJumpHost() {
        return jumpHost;
    }

    public void setJumpHost(String jumpHost) {
        this.jumpHost = jumpHost;
    }

    public String getJumpPort() {
        return jumpPort;
    }

    public void setJumpPort(String jumpPort) {
        this.jumpPort = jumpPort;
    }

    public String getJumpUsername() {
        return jumpUsername;
    }

    public void setJumpUsername(String jumpUsername) {
        this.jumpUsername = jumpUsername;
    }

    public String getJumpAuthType() {
        return jumpAuthType;
    }

    public void setJumpAuthType(String jumpAuthType) {
        this.jumpAuthType = jumpAuthType;
    }

    public boolean isJumpKeyAuth() {
        return AUTH_TYPE_KEY.equals(jumpAuthType);
    }

    public String getJumpPassword() {
        return jumpPassword;
    }

    public void setJumpPassword(String jumpPassword) {
        this.jumpPassword = jumpPassword;
    }

    public String getJumpPrivateKeyPath() {
        return jumpPrivateKeyPath;
    }

    public void setJumpPrivateKeyPath(String jumpPrivateKeyPath) {
        this.jumpPrivateKeyPath = jumpPrivateKeyPath;
    }

    public String getJumpPassphrase() {
        return jumpPassphrase;
    }

    public void setJumpPassphrase(String jumpPassphrase) {
        this.jumpPassphrase = jumpPassphrase;
    }

    public String getAgentRelayUrl() {
        return agentRelayUrl;
    }

    public void setAgentRelayUrl(String agentRelayUrl) {
        this.agentRelayUrl = agentRelayUrl;
    }

    public String getAgentId() {
        return agentId;
    }

    public void setAgentId(String agentId) {
        this.agentId = agentId;
    }

    public String getAgentToken() {
        return agentToken;
    }

    public void setAgentToken(String agentToken) {
        this.agentToken = agentToken;
    }

    @Override
    public String toString() {
        return "HostServerConfig{" +
                "ip='" + ip + '\'' +
                ", port='" + port + '\'' +
                ", displayName='" + displayName + '\'' +
                ", username='" + username + '\'' +
                ", baseDir='" + baseDir + '\'' +
                ", backupDir='" + backupDir + '\'' +
                '}';
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        HostServerConfig that = (HostServerConfig) o;
        return ip.equals(that.ip) && port.equals(that.port) && username.equals(that.username);
    }

    @Override
    public int hashCode() {
        return Objects.hash(ip, port, username);
    }
}
