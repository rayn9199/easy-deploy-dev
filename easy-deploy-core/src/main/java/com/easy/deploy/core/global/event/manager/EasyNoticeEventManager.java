package com.easy.deploy.core.global.event.manager;

import com.easy.deploy.core.global.event.notice.EasyNoticeEvent;
import com.easy.deploy.core.global.event.notice.EasyNoticeListener;

import java.util.ArrayList;
import java.util.List;

public class EasyNoticeEventManager {

    private static List<EasyNoticeListener> listeners = new ArrayList<>();

    public static void addListener(EasyNoticeListener listener) {
        listeners.add(listener);
    }

    public static void removeListener(EasyNoticeListener listener) {
        listeners.remove(listener);
    }

    public static void fireEasyResultEvent(EasyNoticeEvent event) {
        for (EasyNoticeListener listener : listeners) {
            listener.onResult(event);
        }
    }
}
