package com.easy.deploy.ui.event;

import java.util.EventListener;

public interface EasyRepoChangedListener extends EventListener {
    void onEasyRepoChanged(EasyRepoChangedEvent event);
}
