package com.easy.deploy.ui.component.common;

import com.easy.deploy.core.i18n.Messages;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Control;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.stage.Stage;
import javafx.stage.Screen;
import javafx.geometry.Rectangle2D;

public final class WindowChrome {
    private static final double RESIZE_MARGIN = 6;

    private final Stage stage;
    private final Node titleBar;
    private final Button maximizeButton;
    private final double minWidth;
    private final double minHeight;

    private double dragOffsetX;
    private double dragOffsetY;
    private boolean movingWindow;
    private ResizeMode resizeMode = ResizeMode.NONE;
    private WindowBounds resizeStart;
    private double resizeMouseX;
    private double resizeMouseY;

    public WindowChrome(Stage stage, Node titleBar, Button maximizeButton, double minWidth, double minHeight) {
        this.stage = stage;
        this.titleBar = titleBar;
        this.maximizeButton = maximizeButton;
        this.minWidth = minWidth;
        this.minHeight = minHeight;
    }

    public void install(Scene scene) {
        stage.setResizable(true);
        stage.setMinWidth(minWidth);
        stage.setMinHeight(minHeight);
        maximizeButton.setOnAction(event -> toggleMaximize());
        stage.maximizedProperty().addListener((obs, oldValue, maximized) -> updateMaximizeState());
        updateMaximizeState();
        installTitleBarActions();
        installResizeActions(scene);
    }

    public void toggleMaximize() {
        stage.setMaximized(!stage.isMaximized());
    }

    public void restoreDefaultBounds(double width, double height) {
        Rectangle2D screenBounds = currentScreenBounds();
        double restoredWidth = Math.min(width, screenBounds.getWidth());
        double restoredHeight = Math.min(height, screenBounds.getHeight());
        stage.setIconified(false);
        stage.setMaximized(false);
        stage.setWidth(restoredWidth);
        stage.setHeight(restoredHeight);
        stage.setX(screenBounds.getMinX() + (screenBounds.getWidth() - restoredWidth) / 2);
        stage.setY(screenBounds.getMinY() + (screenBounds.getHeight() - restoredHeight) / 2);
    }

    private Rectangle2D currentScreenBounds() {
        return Screen.getScreensForRectangle(stage.getX(), stage.getY(), stage.getWidth(), stage.getHeight())
                .stream().findFirst().map(Screen::getVisualBounds)
                .orElse(Screen.getPrimary().getVisualBounds());
    }

    private void installTitleBarActions() {
        titleBar.setOnMousePressed(event -> {
            if (event.getButton() != MouseButton.PRIMARY || !isBlankTitleBar(event.getTarget())) {
                return;
            }
            if (event.getClickCount() == 2) {
                toggleMaximize();
                event.consume();
                return;
            }
            if (!stage.isMaximized()) {
                movingWindow = true;
                dragOffsetX = stage.getX() - event.getScreenX();
                dragOffsetY = stage.getY() - event.getScreenY();
                event.consume();
            }
        });
        titleBar.setOnMouseDragged(event -> {
            if (!movingWindow || stage.isMaximized() || resizeMode != ResizeMode.NONE) {
                return;
            }
            if (event.isPrimaryButtonDown()) {
                stage.setX(event.getScreenX() + dragOffsetX);
                stage.setY(event.getScreenY() + dragOffsetY);
                event.consume();
            }
        });
    }

    private boolean isBlankTitleBar(Object target) {
        Node current = target instanceof Node node ? node : null;
        while (current != null && current != titleBar) {
            if (current instanceof Control) {
                return false;
            }
            current = current.getParent();
        }
        return current == titleBar;
    }

    private void installResizeActions(Scene scene) {
        scene.addEventFilter(MouseEvent.MOUSE_PRESSED, event -> {
            if (event.getButton() != MouseButton.PRIMARY || stage.isMaximized()) {
                return;
            }
            resizeMode = detectMode(event.getSceneX(), event.getSceneY(), scene.getWidth(), scene.getHeight());
            if (resizeMode != ResizeMode.NONE) {
                resizeStart = new WindowBounds(stage.getX(), stage.getY(), stage.getWidth(), stage.getHeight());
                resizeMouseX = event.getScreenX();
                resizeMouseY = event.getScreenY();
                event.consume();
            }
        });
        scene.addEventFilter(MouseEvent.MOUSE_DRAGGED, event -> {
            if (resizeMode == ResizeMode.NONE || !event.isPrimaryButtonDown()) {
                return;
            }
            WindowBounds resized = resize(resizeStart, resizeMode,
                    event.getScreenX() - resizeMouseX, event.getScreenY() - resizeMouseY, minWidth, minHeight);
            stage.setX(resized.x());
            stage.setY(resized.y());
            stage.setWidth(resized.width());
            stage.setHeight(resized.height());
            event.consume();
        });
        scene.addEventFilter(MouseEvent.MOUSE_RELEASED, event -> {
            movingWindow = false;
            resizeMode = ResizeMode.NONE;
            resizeStart = null;
            scene.setCursor(Cursor.DEFAULT);
        });
        scene.addEventFilter(MouseEvent.MOUSE_MOVED, event -> {
            if (stage.isMaximized()) {
                scene.setCursor(Cursor.DEFAULT);
                return;
            }
            ResizeMode mode = detectMode(event.getSceneX(), event.getSceneY(), scene.getWidth(), scene.getHeight());
            scene.setCursor(cursorFor(mode));
        });
        scene.addEventFilter(MouseEvent.MOUSE_EXITED, event -> {
            if (resizeMode == ResizeMode.NONE) {
                scene.setCursor(Cursor.DEFAULT);
            }
        });
    }

    private void updateMaximizeState() {
        boolean maximized = stage.isMaximized();
        if (maximized) {
            movingWindow = false;
            resizeMode = ResizeMode.NONE;
        }
        maximizeButton.setText(maximized ? "❐" : "□");
        maximizeButton.setAccessibleText(Messages.get(maximized ? "main.restoreWindow" : "main.maximizeWindow"));
        maximizeButton.getTooltip().setText(Messages.get(maximized ? "main.restoreWindow" : "main.maximizeWindow"));
    }

    static ResizeMode detectMode(double x, double y, double width, double height) {
        boolean left = x >= 0 && x <= RESIZE_MARGIN;
        boolean right = x >= width - RESIZE_MARGIN && x <= width;
        boolean top = y >= 0 && y <= RESIZE_MARGIN;
        boolean bottom = y >= height - RESIZE_MARGIN && y <= height;
        if (left && top) return ResizeMode.TOP_LEFT;
        if (right && top) return ResizeMode.TOP_RIGHT;
        if (left && bottom) return ResizeMode.BOTTOM_LEFT;
        if (right && bottom) return ResizeMode.BOTTOM_RIGHT;
        if (left) return ResizeMode.LEFT;
        if (right) return ResizeMode.RIGHT;
        if (top) return ResizeMode.TOP;
        if (bottom) return ResizeMode.BOTTOM;
        return ResizeMode.NONE;
    }

    static WindowBounds resize(WindowBounds start, ResizeMode mode, double deltaX, double deltaY,
                               double minWidth, double minHeight) {
        double x = start.x;
        double y = start.y;
        double width = start.width;
        double height = start.height;
        if (mode.left) {
            width = Math.max(minWidth, start.width - deltaX);
            x = start.x + start.width - width;
        } else if (mode.right) {
            width = Math.max(minWidth, start.width + deltaX);
        }
        if (mode.top) {
            height = Math.max(minHeight, start.height - deltaY);
            y = start.y + start.height - height;
        } else if (mode.bottom) {
            height = Math.max(minHeight, start.height + deltaY);
        }
        return new WindowBounds(x, y, width, height);
    }

    private static Cursor cursorFor(ResizeMode mode) {
        return switch (mode) {
            case LEFT, RIGHT -> Cursor.E_RESIZE;
            case TOP, BOTTOM -> Cursor.S_RESIZE;
            case TOP_LEFT, BOTTOM_RIGHT -> Cursor.NW_RESIZE;
            case TOP_RIGHT, BOTTOM_LEFT -> Cursor.NE_RESIZE;
            case NONE -> Cursor.DEFAULT;
        };
    }

    enum ResizeMode {
        LEFT(true, false, false, false),
        RIGHT(false, true, false, false),
        TOP(false, false, true, false),
        BOTTOM(false, false, false, true),
        TOP_LEFT(true, false, true, false),
        TOP_RIGHT(false, true, true, false),
        BOTTOM_LEFT(true, false, false, true),
        BOTTOM_RIGHT(false, true, false, true),
        NONE(false, false, false, false);

        private final boolean left;
        private final boolean right;
        private final boolean top;
        private final boolean bottom;

        ResizeMode(boolean left, boolean right, boolean top, boolean bottom) {
            this.left = left;
            this.right = right;
            this.top = top;
            this.bottom = bottom;
        }
    }

    record WindowBounds(double x, double y, double width, double height) {
    }
}
