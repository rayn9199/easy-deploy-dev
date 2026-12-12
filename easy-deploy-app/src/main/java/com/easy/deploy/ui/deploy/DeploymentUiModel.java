package com.easy.deploy.ui.deploy;

import com.easy.deploy.core.deploy.bean.EasyHostDeployProgress;
import com.easy.deploy.core.reader.beans.config.HostServerConfig;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 部署任务 UI 模型：保存计划、任务 ID 和逐服务器状态，供按钮、摘要和日志共同绑定。
 */
public final class DeploymentUiModel {

    public enum UiState {
        NOT_READY,
        READY,
        CONFIRMING,
        RUNNING,
        SUCCESS,
        PARTIAL_FAILURE,
        FAILURE
    }

    public enum HostState {
        QUEUED,
        PRE_HOOK,
        BACKUP,
        UPLOADING,
        POST_HOOK,
        SUCCESS,
        WARNING,
        FAILED
    }

    /** 单台主机的部署状态记录 */
    public static final class HostDeployment {
        private final DeploymentPlan.PlannedHost target;
        private HostState state = HostState.QUEUED;
        private String message;

        HostDeployment(DeploymentPlan.PlannedHost target) {
            this.target = target;
        }

        public DeploymentPlan.PlannedHost getTarget() {
            return target;
        }

        public HostState getState() {
            return state;
        }

        public String getMessage() {
            return message;
        }

        public boolean isTerminal() {
            return state == HostState.SUCCESS || state == HostState.WARNING || state == HostState.FAILED;
        }
    }

    private final DeploymentPlan plan;
    private final Map<String, HostDeployment> hostStates = new LinkedHashMap<>();

    public DeploymentUiModel(DeploymentPlan plan) {
        this.plan = plan;
        for (DeploymentPlan.PlannedHost target : plan.getTargets()) {
            hostStates.put(target.stableId(), new HostDeployment(target));
        }
    }

    public DeploymentPlan getPlan() {
        return plan;
    }

    public List<HostDeployment> getHostDeployments() {
        return new ArrayList<>(hostStates.values());
    }

    /** 应用一条进度事件，返回状态是否发生变化 */
    public boolean onProgress(EasyHostDeployProgress progress) {
        String key = DeploymentPlan.stableHostId(progress.getHost());
        HostDeployment deployment = hostStates.get(key);
        if (deployment == null) {
            return false;
        }
        deployment.state = mapStep(progress.getStep());
        deployment.message = progress.getMessage();
        return true;
    }

    private static HostState mapStep(EasyHostDeployProgress.Step step) {
        return switch (step) {
            case QUEUED -> HostState.QUEUED;
            case PRE_HOOK -> HostState.PRE_HOOK;
            case BACKUP -> HostState.BACKUP;
            case UPLOADING -> HostState.UPLOADING;
            case POST_HOOK -> HostState.POST_HOOK;
            case SUCCESS -> HostState.SUCCESS;
            case WARNING -> HostState.WARNING;
            case FAILED -> HostState.FAILED;
        };
    }

    /** 全部主机到达终态后聚合部署结果 */
    public UiState aggregate() {
        long failed = hostStates.values().stream().filter(d -> d.state == HostState.FAILED).count();
        long success = hostStates.values().stream()
                .filter(d -> d.state == HostState.SUCCESS || d.state == HostState.WARNING).count();
        if (failed == 0 && success == hostStates.size()) {
            return UiState.SUCCESS;
        }
        if (success == 0 && failed == hostStates.size()) {
            return UiState.FAILURE;
        }
        return UiState.PARTIAL_FAILURE;
    }

    /** 是否所有主机都已到达终态 */
    public boolean isFinished() {
        return hostStates.values().stream().allMatch(HostDeployment::isTerminal);
    }

    /** 失败主机的重试计划；没有失败主机时返回 null */
    public DeploymentPlan retryPlan(int newRevision) {
        List<DeploymentPlan.PlannedHost> failedTargets = hostStates.values().stream()
                .filter(d -> d.state == HostState.FAILED)
                .map(HostDeployment::getTarget)
                .toList();
        if (failedTargets.isEmpty()) {
            return null;
        }
        return plan.retryWith(failedTargets, newRevision);
    }

    public int successCount() {
        return (int) hostStates.values().stream()
                .filter(d -> d.state == HostState.SUCCESS || d.state == HostState.WARNING).count();
    }

    public int failedCount() {
        return (int) hostStates.values().stream().filter(d -> d.state == HostState.FAILED).count();
    }

    public int totalCount() {
        return hostStates.size();
    }

    public List<HostServerConfig> failedHosts() {
        return hostStates.values().stream()
                .filter(d -> d.state == HostState.FAILED)
                .map(d -> d.target.host())
                .toList();
    }
}
