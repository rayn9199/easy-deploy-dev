package com.easy.deploy.ui.deploy;

import com.easy.deploy.core.deploy.bean.EasyDeployFile;
import com.easy.deploy.core.reader.beans.config.HostServerConfig;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 不可变的部署确认快照。
 * 文件列表或部署目标变化后，旧计划失效，必须重新查看摘要并生成新计划。
 */
public final class DeploymentPlan {

    /** 计划内的单个部署目标主机快照 */
    public record PlannedHost(String stableId, HostServerConfig host,
                              boolean incrementalSync, boolean hooksConfigured) {
    }

    private final String planId;
    private final String repoId;
    private final String repoRoot;
    private final String commitId;
    private final List<EasyDeployFile> files;
    private final List<PlannedHost> targets;
    private final String environment;
    private final Instant createdAt;
    /** 用于过期校验的修订号：文件或目标变化时递增 */
    private final int revision;

    public DeploymentPlan(String repoId, String repoRoot, String commitId, List<EasyDeployFile> files,
                          List<PlannedHost> targets, String environment, int revision) {
        this.planId = UUID.randomUUID().toString();
        this.repoId = repoId;
        this.repoRoot = repoRoot;
        this.commitId = commitId;
        this.files = List.copyOf(files);
        this.targets = List.copyOf(targets);
        this.environment = environment;
        this.createdAt = Instant.now();
        this.revision = revision;
    }

    /** 创建只包含指定主机的重试计划：使用新的计划ID，文件与原计划一致 */
    public DeploymentPlan retryWith(List<PlannedHost> failedTargets, int newRevision) {
        DeploymentPlan retry = new DeploymentPlan(repoId, repoRoot, commitId, new ArrayList<>(files),
                new ArrayList<>(failedTargets), environment, newRevision);
        return retry;
    }

    public String getPlanId() {
        return planId;
    }

    public String getRepoId() {
        return repoId;
    }

    public String getRepoRoot() {
        return repoRoot;
    }

    public String getCommitId() {
        return commitId;
    }

    public List<EasyDeployFile> getFiles() {
        return files;
    }

    public List<PlannedHost> getTargets() {
        return targets;
    }

    public String getEnvironment() {
        return environment;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public int getRevision() {
        return revision;
    }

    /** 主机稳定ID：优先数据库ID，缺失时退化为连接身份（IP+端口+用户名） */
    public static String stableHostId(HostServerConfig host) {
        if (host.getId() > 0) {
            return "id:" + host.getId();
        }
        return (host.getEnv() != null ? host.getEnv() : "") + "/" + host.getIp() + ":" + host.getPort()
                + "/" + host.getUsername();
    }

    /** 主机的防御性快照副本，避免部署期间被编辑表单修改 */
    public static HostServerConfig snapshot(HostServerConfig source) {
        HostServerConfig copy = new HostServerConfig();
        copy.setId(source.getId());
        copy.setEnv(source.getEnv());
        copy.setIp(source.getIp());
        copy.setPort(source.getPort());
        copy.setDisplayName(source.getDisplayName());
        copy.setUsername(source.getUsername());
        copy.setPassword(source.getPassword());
        copy.setBaseDir(source.getBaseDir());
        copy.setBackupDir(source.getBackupDir());
        copy.setAuthType(source.getAuthType());
        copy.setPrivateKeyPath(source.getPrivateKeyPath());
        copy.setPassphrase(source.getPassphrase());
        copy.setChannelType(source.getChannelType());
        copy.setAllowLegacyRsaHostKey(source.isAllowLegacyRsaHostKey());
        copy.setJumpAllowLegacyRsaHostKey(source.isJumpAllowLegacyRsaHostKey());
        copy.setJumpHost(source.getJumpHost());
        copy.setJumpPort(source.getJumpPort());
        copy.setJumpUsername(source.getJumpUsername());
        copy.setJumpAuthType(source.getJumpAuthType());
        copy.setJumpPassword(source.getJumpPassword());
        copy.setJumpPrivateKeyPath(source.getJumpPrivateKeyPath());
        copy.setJumpPassphrase(source.getJumpPassphrase());
        copy.setAgentRelayUrl(source.getAgentRelayUrl());
        copy.setAgentId(source.getAgentId());
        copy.setAgentToken(source.getAgentToken());
        return copy;
    }
}
