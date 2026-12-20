package com.easy.deploy.ui.mcp;

import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.mcp.network.McpApi.*;
import com.easy.deploy.ui.component.common.*;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.concurrent.Task;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.*;
import javafx.stage.FileChooser;
import javafx.stage.Modality;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.util.Duration;

import java.io.File;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;

/** Desktop controls for the network listener. Stdio clients run independently. */
public final class McpDialog {
    private static final AtomicBoolean REVIEW_OPEN = new AtomicBoolean();
    private final DesktopMcpService service;
    private final Stage stage;
    private final Label state = new Label();
    private final Label endpoint = new Label();
    private final Label notice = label("", "text-error");
    private final TextField port = new TextField();
    private final TextField address = new TextField();
    private final TextField keyStore = new TextField();
    private final PasswordField password = new PasswordField();
    private final RadioButton local = new RadioButton(text("loopback"));
    private final RadioButton lan = new RadioButton(text("lan"));
    private final CheckBox auto = new CheckBox(text("auto"));
    private final Button toggle = button("start", this::toggle);
    private final Button save = button("save", this::saveSettings);
    private final TableView<Audit> audit = new TableView<>();
    private final TabPane tabs = new TabPane();
    private final VBox form = new VBox(16);

    public static void show(Stage owner, DesktopMcpService service) {
        try {
            new McpDialog(owner, service).stage.showAndWait();
        } catch (RuntimeException e) {
            EasyToast.error(owner, text("error", e.getMessage()));
        }
    }

    private McpDialog(Stage owner, DesktopMcpService service) {
        this.service = service;
        stage = window(owner, "title");
        Settings settings = service.store().settings();
        port.setText(String.valueOf(settings.port()));
        address.setText(settings.local() ? "" : settings.bindAddress());
        keyStore.setText(settings.keyStore());
        auto.setSelected(settings.autoStart());
        state.getStyleClass().add("tag");
        endpoint.getStyleClass().add("mono");
        Button copy = button("copyUrl", () -> copy(stage, endpoint.getText()));
        copy.setGraphic(EasyIcons.copy());
        copy.getStyleClass().add("icon-button");
        HBox summary = row(state, endpoint, copy, space(), toggle);
        summary.getStyleClass().add("mcp-summary");

        Tab connection = tab("connection", EasyIcons.sliders(), connection(settings));
        Tab clients = tab("clients", EasyIcons.key(), new McpClients(stage, service).content());
        Tab history = tab("audit", EasyIcons.history(), history());
        history.setOnSelectionChanged(e -> {
            if (history.isSelected()) refreshAudit();
        });
        Tab presets = tab("presets", EasyIcons.layers(), new McpPresets(stage, service).content());
        tabs.getTabs().addAll(connection, clients, presets, new McpTaskCenter(stage, service).tab(), history);
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        VBox.setVgrow(tabs, Priority.ALWAYS);
        install(stage, new VBox(summary, tabs), 880, 585);
        updateStatus();
        if (service.startupError() != null && !service.startupError().isBlank()) {
            notice.setText(text("error", service.startupError()));
        }
        stage.setOnHidden(event -> password.clear());
    }

    private Node connection(Settings settings) {
        ToggleGroup modes = new ToggleGroup();
        local.setToggleGroup(modes);
        lan.setToggleGroup(modes);
        modes.selectToggle(settings.local() ? local : lan);
        address.setPromptText("192.168.1.10");
        keyStore.setPromptText(text("p12"));
        password.setPromptText(text("passwordHint"));
        Button browse = button("browse", () -> {
            FileChooser picker = new FileChooser();
            picker.setTitle(text("p12"));
            File file = picker.showOpenDialog(stage);
            if (file != null) keyStore.setText(file.getAbsolutePath());
        });
        HBox.setHgrow(keyStore, Priority.ALWAYS);
        Label hint = label("", "mcp-note");
        hint.setMaxWidth(Double.MAX_VALUE);
        GridPane fields = grid();
        fields.addRow(0, new Label(text("access")), row(local, lan));
        fields.addRow(1, new Label(text("port")), port);
        port.setMaxWidth(135);
        fields.addRow(2, new Label(text("bind")), address);
        fields.addRow(3, new Label(text("certificate")), row(keyStore, browse));
        fields.addRow(4, new Label(text("password")), password);
        fields.add(auto, 1, 5);
        Runnable modeChanged = () -> {
            boolean remote = lan.isSelected();
            fields.getChildren().forEach(node -> {
                int index = GridPane.getRowIndex(node);
                boolean show = index < 2 || (index == 5 ? !remote : remote);
                node.setManaged(show);
                node.setVisible(show);
            });
            password.clear();
            hint.setText(text(remote ? "lanHint" : "loopbackHint"));
        };
        modes.selectedToggleProperty().addListener((obs, old, value) -> modeChanged.run());
        modeChanged.run();
        form.getChildren().addAll(label(text("listener"), "section-header"), fields, hint);
        form.getStyleClass().add("mcp-form");
        ScrollPane scroll = scroll(form);
        VBox.setVgrow(scroll, Priority.ALWAYS);
        HBox.setHgrow(notice, Priority.ALWAYS);
        notice.setMaxWidth(Double.MAX_VALUE);
        return new VBox(12, scroll, row(notice, save));
    }

    private Settings settings() {
        int number;
        try {
            number = Integer.parseInt(port.getText().strip());
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(text("invalidPort"));
        }
        if (number < 1 || number > 65535) throw new IllegalArgumentException(text("invalidPort"));
        if (lan.isSelected() && (address.getText().isBlank() || "127.0.0.1".equals(address.getText().strip())
                || keyStore.getText().isBlank())) throw new IllegalArgumentException(text("missingTls"));
        return new Settings(local.isSelected() ? "127.0.0.1" : address.getText().strip(), number,
                local.isSelected() && auto.isSelected(), local.isSelected() ? "" : keyStore.getText().strip());
    }

    private void saveSettings() {
        try {
            service.store().save(settings());
            updateStatus();
            EasyToast.success(stage, Messages.get("common.settingsSaved"));
        } catch (RuntimeException ex) {
            notice.setText(text("error", ex.getMessage()));
        }
    }

    private void toggle() {
        boolean stop = service.running();
        Settings next;
        try {
            next = stop ? null : settings();
        } catch (RuntimeException ex) {
            tabs.getSelectionModel().selectFirst();
            notice.setText(text("error", ex.getMessage()));
            return;
        }
        char[] secret = password.getText().toCharArray();
        password.clear();
        Task<Void> change = new Task<>() {
            @Override protected Void call() throws Exception {
                try {
                    if (stop) service.stop();
                    else service.start(next, secret);
                    return null;
                } finally {
                    Arrays.fill(secret, '\0');
                }
            }
        };
        change.setOnSucceeded(event -> updateStatus());
        change.setOnFailed(event -> {
            updateStatus();
            tabs.getSelectionModel().selectFirst();
            notice.setText(text("error", change.getException().getMessage()));
        });
        toggle.setText(text(stop ? "stopping" : "starting"));
        stage.getScene().getRoot().setDisable(true);
        Thread.ofPlatform().daemon().start(change);
    }

    private void updateStatus() {
        stage.getScene().getRoot().setDisable(false);
        boolean running = service.running();
        Settings active = service.current();
        endpoint.setText((active == null ? service.store().settings() : active).endpoint());
        state.setText(text(running ? "running" : "stopped"));
        state.getStyleClass().removeAll("success", "neutral");
        state.getStyleClass().add(running ? "success" : "neutral");
        toggle.setText(text(running ? "stop" : "start"));
        toggle.getStyleClass().removeAll("primary", "danger");
        toggle.getStyleClass().add(running ? "danger" : "primary");
        form.setDisable(running);
        save.setDisable(running);
        notice.getStyleClass().removeAll("field-hint", "text-error");
        notice.getStyleClass().add(running ? "field-hint" : "text-error");
        notice.setText(running ? text("locked") : "");
    }

    private Node history() {
        DateTimeFormatter date = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());
        column(audit, "time", 166, event -> date.format(Instant.ofEpochMilli(event.time())));
        column(audit, "client", 135, Audit::client);
        column(audit, "operation", 165, Audit::operation);
        column(audit, "duration", 86, event -> event.durationMs() + " ms");
        column(audit, "result", 150, Audit::result);
        EasyTableStyles.fitScrollableColumns(audit);
        audit.setPlaceholder(EasyEmptyState.create(text("noHistory"), text("historyHint")));
        VBox.setVgrow(audit, Priority.ALWAYS);
        Button refresh = new Button(Messages.get("common.refresh"), EasyIcons.refresh());
        refresh.setOnAction(event -> refreshAudit());
        return new VBox(14, row(label(text("events"), "section-header"), space(), refresh), audit);
    }

    private void refreshAudit() {
        try {
            audit.getItems().setAll(service.store().history());
        } catch (RuntimeException ex) {
            EasyToast.error(stage, text("error", ex.getMessage()));
        }
    }

    /** Never queue multiple destructive prompts or let a delayed FX task approve a timed-out request. */
    public static boolean approve(Stage owner, Approval request) {
        if (Platform.isFxApplicationThread() || !REVIEW_OPEN.compareAndSet(false, true)) return false;
        CompletableFuture<Boolean> decision = new CompletableFuture<>();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(90);
        try {
            Platform.runLater(() -> {
                try {
                    if (!decision.isDone() && owner.isShowing() && System.nanoTime() < deadline) {
                        review(modalOwner(owner), request, decision, deadline);
                    }
                } catch (RuntimeException ex) {
                    decision.complete(false);
                }
                if (!owner.isShowing()) decision.complete(false);
            });
            long remaining = deadline - System.nanoTime();
            return remaining > 0 && decision.get(remaining, TimeUnit.NANOSECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return false;
        } catch (ExecutionException | TimeoutException | IllegalStateException ex) {
            return false;
        } finally {
            decision.complete(false);
            REVIEW_OPEN.set(false);
        }
    }

    // Returning focus to the main stage can hide its still-modal task center after approval.
    private static Stage modalOwner(Stage root) {
        for (var window : javafx.stage.Window.getWindows()) {
            if (window instanceof Stage child && child.isShowing() && child.getOwner() == root
                    && child.getModality() != Modality.NONE) {
                return modalOwner(child);
            }
        }
        return root;
    }

    private static void review(Stage owner, Approval request, CompletableFuture<Boolean> decision, long deadline) {
        Stage prompt = new Stage();
        prompt.initOwner(owner);
        prompt.initModality(Modality.APPLICATION_MODAL);
        prompt.setTitle(text("review"));
        Label warning = label(text("reviewHint"), "text-warning");
        warning.setGraphic(EasyIcons.warning());
        ScrollPane details = McpReview.content(request);
        VBox.setVgrow(details, Priority.ALWAYS);
        Button reject = button("deny", prompt::close);
        reject.setDefaultButton(true);
        reject.setCancelButton(true);
        Button approve = button("approve", () -> {
            decision.complete(System.nanoTime() < deadline && owner.isShowing());
            prompt.close();
        });
        approve.getStyleClass().add("danger");
        Label countdown = label("", "field-hint");
        Runnable tick = () -> {
            long remaining = deadline - System.nanoTime();
            if (remaining <= 0 || decision.isDone()) prompt.close();
            else countdown.setText(text("expires", (long) Math.ceil(remaining / 1e9)));
        };
        Timeline timer = new Timeline(new KeyFrame(Duration.seconds(1), e -> tick.run()));
        timer.setCycleCount(Timeline.INDEFINITE);
        prompt.setOnHidden(event -> {
            timer.stop();
            decision.complete(false);
        });
        VBox content = new VBox(14, warning, details, row(countdown, space(), reject, approve));
        content.getStyleClass().add("mcp-panel");
        install(prompt, content, 805, 515);
        if (decision.isDone() || System.nanoTime() >= deadline) return;
        decision.whenComplete((value, error) -> Platform.runLater(prompt::close));
        prompt.show();
        reject.requestFocus();
        timer.play();
        tick.run();
    }

    static Stage window(Stage owner, String title) {
        Stage dialog = new Stage();
        dialog.initOwner(owner);
        dialog.initModality(Modality.WINDOW_MODAL);
        dialog.setTitle(text(title));
        return dialog;
    }

    static void install(Stage stage, Parent root, int width, int height) {
        root.getStyleClass().add("mcp");
        WindowChrome.installWithHeader(stage, root, width,
                Math.min(height, Screen.getPrimary().getVisualBounds().getHeight() - 96));
        stage.getScene().getStylesheets().add(McpDialog.class.getResource("/ui/mcp.css").toExternalForm());
    }

    static String text(String key, Object... args) {
        String messageKey = "ui.mcp." + key;
        return Messages.get(messageKey, args);
    }

    static HBox row(Node... children) {
        HBox box = new HBox(10, children);
        box.setAlignment(Pos.CENTER_LEFT);
        return box;
    }

    static Label label(String text, String style) {
        Label label = new Label(text);
        label.setWrapText(true);
        label.getStyleClass().add(style);
        return label;
    }

    static Button button(String key, Runnable action) {
        Button button = new Button(text(key));
        button.setMinWidth(Region.USE_PREF_SIZE);
        button.setOnAction(e -> action.run());
        return button;
    }

    static Region space() {
        Region space = new Region();
        HBox.setHgrow(space, Priority.ALWAYS);
        return space;
    }

    static GridPane grid() {
        GridPane grid = new GridPane();
        grid.setHgap(18);
        grid.setVgap(12);
        ColumnConstraints first = new ColumnConstraints(125);
        ColumnConstraints second = new ColumnConstraints();
        second.setHgrow(Priority.ALWAYS);
        grid.getColumnConstraints().addAll(first, second);
        return grid;
    }

    static ScrollPane scroll(Node content) {
        ScrollPane scroll = new ScrollPane(content);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        return scroll;
    }

    static Tab tab(String key, Node icon, Node content) {
        Tab tab = new Tab(text(key), content);
        tab.setGraphic(icon);
        return tab;
    }

    static <T> void column(TableView<T> table, String title, int width, Function<T, String> value) {
        TableColumn<T, String> column = new TableColumn<>(text(title));
        column.setMinWidth(Math.min(width, 115));
        column.setPrefWidth(width);
        column.setCellValueFactory(cell -> new ReadOnlyStringWrapper(value.apply(cell.getValue())));
        column.setCellFactory(EasyTableStyles.createEllipsisCellFactory(false));
        table.getColumns().add(column);
    }

    static void copy(Stage window, String value) {
        try {
            ClipboardContent clipboard = new ClipboardContent();
            clipboard.putString(value);
            if (Clipboard.getSystemClipboard().setContent(clipboard)) {
                EasyToast.success(window, text("copied"));
                return;
            }
        } catch (IllegalStateException unavailable) {
            // The system clipboard may be temporarily unavailable.
        }
        EasyToast.error(window, text("copyFailed"));
    }
}
