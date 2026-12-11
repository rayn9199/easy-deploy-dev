package com.easy.deploy.ui.component.common;

import com.easy.deploy.ui.theme.EasyTheme;
import javafx.animation.PauseTransition;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.stage.Popup;
import javafx.stage.Window;
import javafx.util.Duration;

/**
 * 非阻断的轻量反馈 Toast：成功、信息等操作结果不打断当前工作流，
 * 安全、未保存和不可恢复操作仍使用模态确认。
 */
public final class EasyToast {

    public enum Type {
        SUCCESS("success"),
        INFO("info"),
        WARNING("warning"),
        ERROR("error");

        private final String styleClass;

        Type(String styleClass) {
            this.styleClass = styleClass;
        }
    }

    private static final Duration AUTO_HIDE_DELAY = Duration.seconds(4);

    private EasyToast() {
    }

    /**
     * 在宿主窗口右下角展示 Toast，自动消失，点击可立即关闭。
     */
    public static void show(Window owner, Type type, String message) {
        if (owner == null || message == null || message.isEmpty()) {
            return;
        }
        Label label = new Label(message);
        label.setWrapText(true);
        label.setMaxWidth(360);
        HBox box = new HBox(label);
        box.setAlignment(Pos.CENTER_LEFT);
        box.getStyleClass().addAll("toast", type.styleClass);

        Popup popup = new Popup();
        popup.getContent().add(box);
        popup.setAutoFix(true);
        popup.setHideOnEscape(true);

        PauseTransition delay = new PauseTransition(AUTO_HIDE_DELAY);
        delay.setOnFinished(event -> popup.hide());
        box.setOnMouseClicked(event -> {
            delay.stop();
            popup.hide();
        });

        double x = owner.getX() + owner.getWidth() - 400;
        double y = owner.getY() + owner.getHeight() - 80;
        popup.show(owner, x, y);
        delay.play();
    }

    public static void success(Window owner, String message) {
        show(owner, Type.SUCCESS, message);
    }

    public static void info(Window owner, String message) {
        show(owner, Type.INFO, message);
    }

    public static void warning(Window owner, String message) {
        show(owner, Type.WARNING, message);
    }

    public static void error(Window owner, String message) {
        show(owner, Type.ERROR, message);
    }
}
