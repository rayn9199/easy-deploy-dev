package com.easy.deploy.ui.event;

import java.util.EventListener;

public interface EasyIdeaVersionChangedListener  extends EventListener {
    void onIdeaVersionChanged(EasyIdeaVersionChangedEvent event);
}
