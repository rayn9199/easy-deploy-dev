package com.easy.deploy.core.deploy.bean;

import com.easy.deploy.core.reader.beans.config.HostServerConfig;

/**
 * 单台主机的部署进度/结果事件。
 * 步骤事件（PRE_HOOK/BACKUP/UPLOADING/POST_HOOK）表示该主机当前执行阶段；
 * SUCCESS/WARNING/FAILED 为最终状态。
 */
public class EasyHostDeployProgress {

    public enum Step {
        QUEUED,
        PRE_HOOK,
        BACKUP,
        UPLOADING,
        POST_HOOK,
        SUCCESS,
        WARNING,
        FAILED
    }

    private final HostServerConfig host;
    private final Step step;
    private final String message;

    public EasyHostDeployProgress(HostServerConfig host, Step step, String message) {
        this.host = host;
        this.step = step;
        this.message = message;
    }

    public HostServerConfig getHost() {
        return host;
    }

    public Step getStep() {
        return step;
    }

    public String getMessage() {
        return message;
    }

    public boolean isTerminal() {
        return step == Step.SUCCESS || step == Step.WARNING || step == Step.FAILED;
    }

    public boolean isSuccess() {
        return step == Step.SUCCESS || step == Step.WARNING;
    }
}
