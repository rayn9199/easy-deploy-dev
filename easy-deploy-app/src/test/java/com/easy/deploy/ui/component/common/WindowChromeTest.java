package com.easy.deploy.ui.component.common;

import javafx.application.ConditionalFeature;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.effect.DropShadow;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.stage.WindowEvent;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class WindowChromeTest {
    @Test
    void customDialogKeepsItsSizeAndShadowWithoutAnOuterFrame() throws Exception {
        FxTestSupport.run(() -> {
            Stage stage = new Stage();
            WindowChrome.installWithHeader(stage, new StackPane(), 400, 180);
            checkShadow(stage);
            assertEquals(400, stage.getScene().lookup(".window-frame").getLayoutBounds().getWidth());
        });
    }

    @Test
    void alertsUseTheSameTransparentFrameBeforeFirstPaint() throws Exception {
        FxTestSupport.run(() -> {
            Alert alert = EasyAlert.create(Alert.AlertType.CONFIRMATION);
            Stage stage = (Stage) alert.getDialogPane().getScene().getWindow();
            stage.fireEvent(new WindowEvent(stage, WindowEvent.WINDOW_SHOWING));
            stage.getScene().getRoot().autosize();
            checkShadow(stage);
        });
    }

    private static void checkShadow(Stage stage) {
        assertEquals(StageStyle.TRANSPARENT, stage.getStyle());
        Scene scene = stage.getScene();
        assertEquals(Color.TRANSPARENT, scene.getFill());
        StackPane shell = assertInstanceOf(StackPane.class, scene.getRoot());
        shell.applyCss();
        shell.layout();
        Region frame = assertInstanceOf(Region.class, shell.getChildren().getFirst());
        assertInstanceOf(DropShadow.class, frame.getEffect());
        assertNull(frame.getBorder());
        if (!Platform.isSupported(ConditionalFeature.TRANSPARENT_WINDOW)) {
            assertEquals(Insets.EMPTY, shell.getPadding());
            return;
        }
        var pixels = scene.snapshot(null).getPixelReader();
        int y = (int) (scene.getHeight() / 2);
        int x = (int) shell.getPadding().getLeft();
        assertEquals(0, pixels.getColor(0, y).getOpacity(), 0.01);
        double alpha = pixels.getColor(x - 2, y).getOpacity();
        assertTrue(alpha > 0 && alpha < 1, "Only the translucent shadow should be visible outside the frame");
    }
}
