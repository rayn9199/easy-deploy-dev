package com.easy.deploy.ui.component.common;

import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;

public final class UiStyles {
    public static final int TITLE_BAR_HEIGHT = 36;
    public static final int CONTROL_HEIGHT = 30;
    public static final int SECTION_TITLE_HEIGHT = 28;
    public static final int TABLE_ROW_HEIGHT = 28;
    public static final int CONTENT_INSET = 8;
    public static final int SPLIT_HIT_SIZE = 4;

    private static final String STYLESHEET = "/styles/app.css";

    private UiStyles() {
    }

    public static void apply(Scene scene) {
        String stylesheet = UiStyles.class.getResource(STYLESHEET).toExternalForm();
        if (!scene.getStylesheets().contains(stylesheet)) {
            scene.getStylesheets().add(stylesheet);
        }
    }

    public static Label sectionTitle(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("section-title");
        label.setMaxWidth(Double.MAX_VALUE);
        label.setPrefHeight(SECTION_TITLE_HEIGHT);
        label.setMinHeight(SECTION_TITLE_HEIGHT);
        label.setMaxHeight(SECTION_TITLE_HEIGHT);
        return label;
    }

    public static void denseTable(TableView<?> tableView) {
        tableView.setFixedCellSize(TABLE_ROW_HEIGHT);
        tableView.getStyleClass().add("dense-table");
    }

    public static void primary(Button button) {
        button.getStyleClass().add("primary");
    }

    public static void danger(Button button) {
        button.getStyleClass().add("danger");
    }

    public static void iconButton(Button button) {
        button.getStyleClass().add("icon-button");
        button.setMinSize(36, 36);
        button.setPrefSize(36, 36);
    }
}
