package com.easy.deploy.ui.component.menu.host;

import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.core.ssh.HostKeyNegotiationException;
import com.easy.deploy.ui.component.common.WindowChrome;
import javafx.scene.control.Button;
import javafx.scene.control.TextArea;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.HBox;
import javafx.stage.Modality;
import javafx.stage.Stage;

/** Reuse the same diagnostic actions in the host list and the unsaved connection form. */
final class HostKeyHelp {
    private HostKeyHelp() {}

    static HBox actions(Stage owner, HostKeyNegotiationException failure, Runnable openSettings) {
        Button details = new Button(Messages.get("host.test.details"));
        details.getStyleClass().add("link-button");
        details.setOnAction(event -> showDetails(owner, failure));
        HBox actions = new HBox(12, details);
        if (failure.isCompatibilityAvailable()) {
            Button settings = new Button(Messages.get("host.test.openSettings"));
            settings.getStyleClass().add("link-button");
            settings.setOnAction(event -> openSettings.run());
            actions.getChildren().add(settings);
        }
        return actions;
    }

    private static void showDetails(Stage owner, HostKeyNegotiationException failure) {
        Stage dialog = new Stage();
        dialog.initOwner(owner);
        dialog.initModality(Modality.WINDOW_MODAL);
        dialog.setTitle(Messages.get("host.test.details"));
        TextArea diagnostic = new TextArea(failure.getMessage() + "\n\n" + failure.getCause().getMessage());
        diagnostic.setEditable(false);
        diagnostic.setWrapText(true);
        WindowChrome.installWithHeader(dialog, diagnostic, 590, 270);
        dialog.getScene().setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ESCAPE) dialog.close();
        });
        dialog.show();
    }
}
