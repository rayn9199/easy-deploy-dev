package com.easy.deploy.ui.component.common;

import javafx.scene.control.Alert;
import javafx.stage.StageStyle;
import javafx.stage.WindowEvent;

public final class EasyAlert {

    private EasyAlert() {
    }

    public static Alert create(Alert.AlertType type) {
        Alert alert = new Alert(type);
        alert.initStyle(StageStyle.TRANSPARENT);
        // JavaFX 在显示 Dialog 时重设场景根节点，需等窗口即将显示时再包裹阴影。
        alert.getDialogPane().getScene().getWindow().addEventHandler(
                WindowEvent.WINDOW_SHOWING, event -> WindowChrome.decorate(alert));
        return alert;
    }
}
