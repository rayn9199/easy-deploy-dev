package com.easy.deploy.core.global.event.alert;

import java.util.ArrayList;
import java.util.List;

public class EasyGlobalAlertUtils {
    private static final List<EasyGlobalAlertListener> listeners = new ArrayList<>();

    public static void addListener(EasyGlobalAlertListener listener) {
        listeners.add(listener);
    }

    public static void removeListener(EasyGlobalAlertListener listener) {
        listeners.remove(listener);
    }

    public static void fireAlertEvent(String message) {
        for (EasyGlobalAlertListener listener : listeners) {
            listener.onAlert(message);
        }
    }
}
