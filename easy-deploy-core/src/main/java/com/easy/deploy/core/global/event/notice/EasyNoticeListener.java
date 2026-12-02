package com.easy.deploy.core.global.event.notice;

import java.util.EventListener;

public interface EasyNoticeListener extends EventListener {
    void onResult(EasyNoticeEvent event);
}
