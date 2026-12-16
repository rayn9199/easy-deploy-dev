package com.easy.deploy.ui.component;

import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.ui.component.common.EasyIcons;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.StackPane;

public class EasySearchPane extends StackPane {
    private final TextField field = new TextField();

    public EasySearchPane() {
        field.getStyleClass().add("search-field");
        field.setPromptText(Messages.get("ui.searchPrompt"));
        field.setAccessibleText(field.getPromptText());
        field.setTooltip(new Tooltip(Messages.get("ui.searchHelp")));
        var icon = EasyIcons.search();
        icon.setMouseTransparent(true);
        setAlignment(icon, Pos.CENTER_LEFT);
        setMargin(icon, new Insets(0, 0, 0, 9));

        Label shortcut = new Label(System.getProperty("os.name").startsWith("Mac") ? "⌘ F" : "Ctrl F");
        shortcut.getStyleClass().add("key-hint");
        shortcut.setMouseTransparent(true);
        shortcut.visibleProperty().bind(field.textProperty().isEmpty());
        setAlignment(shortcut, Pos.CENTER_RIGHT);
        setMargin(shortcut, new Insets(0, 8, 0, 0));

        Button clear = new Button("", EasyIcons.close());
        clear.getStyleClass().add("icon-button");
        clear.setAccessibleText(Messages.get("ui.clearSearch"));
        clear.setTooltip(new Tooltip(clear.getAccessibleText()));
        clear.visibleProperty().bind(field.textProperty().isNotEmpty());
        clear.setOnAction(event -> {
            field.clear();
            field.requestFocus();
        });
        setAlignment(clear, Pos.CENTER_RIGHT);
        field.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ESCAPE) {
                field.clear();
                event.consume();
            }
        });
        getChildren().addAll(field, icon, shortcut, clear);
        setMinWidth(210);
        setPrefWidth(365);
        setMaxWidth(420);
    }

    public TextField getSearchField() { return field; }
}
