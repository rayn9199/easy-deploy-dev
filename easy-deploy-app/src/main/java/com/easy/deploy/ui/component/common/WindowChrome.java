package com.easy.deploy.ui.component.common;

import com.easy.deploy.ui.theme.EasyTheme;
import javafx.application.ConditionalFeature;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Dialog;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.stage.Stage;
import javafx.stage.StageStyle;

/**
 * 无边框窗口的窗口化行为：标题栏拖动、边缘缩放与双击最大化/还原。
 */
public final class WindowChrome {

    /** 边缘缩放感应区宽度 */
    private static final double RESIZE_MARGIN = 6;

    // 与 .window-frame 的阴影半径 16、垂直偏移 4 对齐，避免底部阴影被截断。
    private static final Insets SHADOW_INSETS = new Insets(12, 16, 20, 16);

    private WindowChrome() {
    }

    private static Insets shadowInsets() {
        // 不支持透明窗口的桌面会退回不透明窗口，不能在四周预留实色空白。
        return Platform.isSupported(ConditionalFeature.TRANSPARENT_WINDOW) ? SHADOW_INSETS : Insets.EMPTY;
    }

    public static StackPane createShadowShell(Parent content) {
        content.getStyleClass().add("window-frame");
        StackPane shell = new StackPane(content);
        shell.getStyleClass().add("window-shell");
        shell.setPadding(shadowInsets());
        return shell;
    }

    public static Scene createShadowScene(Parent content, double width, double height) {
        StackPane shell = createShadowShell(content);
        Insets padding = shell.getPadding();
        return new Scene(shell, width + padding.getLeft() + padding.getRight(),
                height + padding.getTop() + padding.getBottom(), Color.TRANSPARENT);
    }

    public static void install(Stage stage, Parent content, Node dragArea, double width, double height) {
        if (!stage.isShowing()) {
            stage.initStyle(StageStyle.TRANSPARENT);
        }
        stage.setScene(EasyTheme.apply(createShadowScene(content, width, height)));
        if (dragArea != null) {
            enableDrag(stage, dragArea);
        }
    }

    /** 管理窗口的尺寸上限包含阴影，避免超出主窗口。 */
    public static void installWithinOwner(Stage stage, Parent content, Node dragArea, double width, double height) {
        Insets padding = shadowInsets();
        install(stage, content, dragArea,
                Math.min(width, stage.getOwner().getWidth() - padding.getLeft() - padding.getRight()),
                Math.min(height, stage.getOwner().getHeight() - padding.getTop() - padding.getBottom()));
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
        scene.setFill(Color.TRANSPARENT);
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
