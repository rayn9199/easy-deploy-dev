package com.easy.deploy.ui.event;

import java.util.EventListener;

public interface EasyMenuClickedListener extends EventListener {
    void onRefresh(EasyMenuClickedEvent event);

    void onEasyRepoChanged(EasyRepoChangedEvent event);
}
