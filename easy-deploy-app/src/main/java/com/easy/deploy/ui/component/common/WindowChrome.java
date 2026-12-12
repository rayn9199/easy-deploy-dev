package com.easy.deploy.ui.component.common;

import javafx.scene.Cursor;
import javafx.scene.Parent;
import javafx.scene.input.MouseButton;
import javafx.stage.Stage;

/**
 * 无边框窗口的窗口化行为：标题栏拖动、边缘缩放与双击最大化/还原。
 */
public final class WindowChrome {

    /** 边缘缩放感应区宽度 */
    private static final double RESIZE_MARGIN = 6;

    private WindowChrome() {
    }

    public static javafx.scene.layout.StackPane createShadowShell(Parent content) {
        content.getStyleClass().add("window-frame");
        javafx.scene.layout.StackPane shell = new javafx.scene.layout.StackPane(content);
        shell.getStyleClass().add("window-shell");
        return shell;
    }

    public static void enableDrag(Stage stage, javafx.scene.Node titleBar) {
        final double[] offset = new double[2];
        titleBar.setOnMousePressed(event -> {
            if (event.getButton() == MouseButton.PRIMARY) {
                offset[0] = stage.getX() - event.getScreenX();
                offset[1] = stage.getY() - event.getScreenY();
            }
        });
        titleBar.setOnMouseDragged(event -> {
            if (!stage.isMaximized() && event.isPrimaryButtonDown()) {
                stage.setX(event.getScreenX() + offset[0]);
                stage.setY(event.getScreenY() + offset[1]);
            }
        });
    }

    /**
     * 为无边框窗口补齐右、下、右下角边缘拖拽缩放。
     */
    public static void enableResize(Stage stage, Parent root) {
        root.setOnMouseMoved(event -> {
            if (stage.isMaximized()) {
                root.setCursor(Cursor.DEFAULT);
                return;
            }
            root.setCursor(cursorFor(stage, event.getSceneX(), event.getSceneY()));
        });
        root.setOnMouseDragged(event -> {
            if (stage.isMaximized()) {
                return;
            }
            Cursor cursor = root.getCursor();
            if (cursor == Cursor.E_RESIZE || cursor == Cursor.SE_RESIZE) {
                stage.setWidth(Math.max(stage.getMinWidth(), event.getScreenX() - stage.getX()));
            }
            if (cursor == Cursor.S_RESIZE || cursor == Cursor.SE_RESIZE) {
                stage.setHeight(Math.max(stage.getMinHeight(), event.getScreenY() - stage.getY()));
            }
        });
    }

    private static Cursor cursorFor(Stage stage, double sceneX, double sceneY) {
        boolean right = sceneX >= stage.getWidth() - RESIZE_MARGIN;
        boolean bottom = sceneY >= stage.getHeight() - RESIZE_MARGIN;
        if (right && bottom) {
            return Cursor.SE_RESIZE;
        }
        if (right) {
            return Cursor.E_RESIZE;
        }
        if (bottom) {
            return Cursor.S_RESIZE;
        }
        return Cursor.DEFAULT;
    }

    /**
     * 双击标题栏在最大化与还原之间切换。
     */
    public static void enableMaximizeOnDoubleClick(Stage stage, javafx.scene.Node titleBar) {
        titleBar.setOnMouseClicked(event -> {
            if (event.getClickCount() == 2 && event.getButton() == MouseButton.PRIMARY) {
                stage.setMaximized(!stage.isMaximized());
            }
        });
    }
}
