package com.easy.deploy.core.global.event.alert;

import java.util.EventListener;

public interface EasyGlobalAlertListener extends EventListener {
    void onAlert(String message);
}
