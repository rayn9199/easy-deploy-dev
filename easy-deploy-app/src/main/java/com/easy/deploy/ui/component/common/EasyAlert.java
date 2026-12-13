package com.easy.deploy.ui.component.common;

import javafx.scene.control.Alert;

public final class EasyAlert {

    private EasyAlert() {
    }

    public static Alert create(Alert.AlertType type) {
        Alert alert = new Alert(type);
        javafx.stage.Stage stage = (javafx.stage.Stage) alert.getDialogPane().getScene().getWindow();
        stage.initStyle(javafx.stage.StageStyle.UNDECORATED);
        alert.setOnShowing(event -> javafx.application.Platform.runLater(() -> WindowChrome.decorate(alert)));
        return alert;
    }
}
