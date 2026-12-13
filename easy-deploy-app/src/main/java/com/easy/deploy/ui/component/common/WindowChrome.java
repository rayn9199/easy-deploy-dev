package com.easy.deploy.ui.component.common;

import javafx.scene.Cursor;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Dialog;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.BorderPane;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import com.easy.deploy.ui.theme.EasyTheme;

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

    public static Scene createShadowScene(Parent content, double width, double height) {
        Scene scene = new Scene(createShadowShell(content), width + 24, height + 24);
        scene.setFill(javafx.scene.paint.Color.TRANSPARENT);
        return scene;
    }

    public static void install(Stage stage, Parent content, javafx.scene.Node dragArea,
                               double width, double height) {
        if (!stage.isShowing()) {
            stage.initStyle(StageStyle.UNDECORATED);
        }
        Scene scene = EasyTheme.apply(createShadowScene(content, width, height));
        stage.setScene(scene);
        if (dragArea != null) {
            enableDrag(stage, dragArea);
        }
    }

    public static void installWithHeader(Stage stage, Parent content, double width, double height) {
        BorderPane root = new BorderPane();
        root.getStyleClass().add("dialog-root");
        javafx.scene.layout.HBox header = createHeader(stage);
        root.setTop(header);
        root.setCenter(content);
        install(stage, root, header, width, height + 48);
    }

    public static void decorate(Dialog<?> dialog) {
        javafx.scene.control.DialogPane dialogPane = dialog.getDialogPane();
        Scene scene = dialogPane.getScene();
        Stage stage = (Stage) scene.getWindow();
        BorderPane root = new BorderPane();
        root.getStyleClass().add("dialog-root");
        javafx.scene.layout.HBox header = createHeader(stage);
        root.setTop(header);
        root.setCenter(scene.getRoot());
        scene.setRoot(createShadowShell(root));
        scene.setFill(javafx.scene.paint.Color.TRANSPARENT);
        EasyTheme.apply(scene);
        enableDrag(stage, header);
        stage.sizeToScene();
    }

    private static javafx.scene.layout.HBox createHeader(Stage stage) {
        javafx.scene.control.Label title = new javafx.scene.control.Label();
        title.textProperty().bind(stage.titleProperty());
        title.getStyleClass().add("section-header");
        javafx.scene.layout.Region spacer = new javafx.scene.layout.Region();
        javafx.scene.layout.HBox.setHgrow(spacer, javafx.scene.layout.Priority.ALWAYS);
        javafx.scene.control.Button closeButton = new javafx.scene.control.Button();
        closeButton.setGraphic(EasyIcons.close());
        closeButton.getStyleClass().add("window-button");
        closeButton.setAccessibleText(com.easy.deploy.core.i18n.Messages.get("common.close"));
        closeButton.setOnAction(event -> stage.close());
        javafx.scene.layout.HBox header = new javafx.scene.layout.HBox(10, title, spacer, closeButton);
        header.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        header.getStyleClass().add("dialog-header");
        return header;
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
