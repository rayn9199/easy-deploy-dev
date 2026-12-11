package com.easy.deploy.core.deploy.event;

import com.easy.deploy.core.deploy.bean.EasyHostDeployProgress;

import java.util.EventListener;

/**
 * 单台主机部署进度/结果监听器
 */
public interface EasyHostDeployProgressListener extends EventListener {

    void onHostDeployProgress(EasyHostDeployProgress progress);
}
