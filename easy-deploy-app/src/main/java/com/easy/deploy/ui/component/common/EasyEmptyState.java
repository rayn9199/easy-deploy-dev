package com.easy.deploy.ui.component.common;

import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;

public final class EasyEmptyState {

    private EasyEmptyState() {
    }

    public static VBox create(String titleText, String hintText) {
        javafx.scene.shape.SVGPath icon = EasyIcons.file();
        icon.setStroke(Color.web("#B7C4CF"));
        Label title = new Label(titleText);
        title.getStyleClass().add("empty-state-title");
        Label hint = new Label(hintText);
        hint.getStyleClass().add("empty-state-hint");
        hint.setWrapText(true);
        VBox box = new VBox(8, icon, title, hint);
        box.setAlignment(Pos.CENTER);
        box.getStyleClass().add("empty-state");
        return box;
    }
}
