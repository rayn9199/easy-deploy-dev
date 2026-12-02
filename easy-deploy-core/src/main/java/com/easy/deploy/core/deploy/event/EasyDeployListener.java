package com.easy.deploy.core.deploy.event;

import java.util.EventListener;

public interface EasyDeployListener extends EventListener {
    void onMessage(EasyDeployEvent event);
}
