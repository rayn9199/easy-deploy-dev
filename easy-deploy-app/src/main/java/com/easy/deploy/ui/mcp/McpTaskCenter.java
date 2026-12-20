package com.easy.deploy.ui.mcp;

import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.mcp.network.WorkflowTasks;
import com.easy.deploy.ui.component.common.*;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.scene.control.*;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.stage.WindowEvent;
import javafx.util.Duration;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static com.easy.deploy.ui.mcp.McpDialog.*;

/** Poll only while the task center is visible. Match selection by ID across snapshots. */
final class McpTaskCenter {
    private final Stage owner;
    private final DesktopMcpService service;
    private final TableView<Map<String, Object>> table = new TableView<>();
    private final TextArea logs = new TextArea();
    private final Button cancel = button("cancelTask", this::cancelSelected);
    private final ProgressBar progress = new ProgressBar(0);
    private final Label taskId = label("", "mono");

    McpTaskCenter(Stage owner, DesktopMcpService service) {
        this.owner = owner;
        this.service = service;
    }

    Tab tab() {
        DateTimeFormatter date = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());
        column(table, "time", 164, item -> date.format(Instant.ofEpochMilli((long) item.get("time"))));
        column(table, "client", 160, item -> item.get("client").toString());
        column(table, "operation", 175, item -> item.get("operation").toString());
        column(table, "taskStatus", 165, item -> text("status." + item.get("status")));
        column(table, "progress", 98, item -> item.get("progress") + "%");
        EasyTableStyles.fitScrollableColumns(table);
        table.setPlaceholder(EasyEmptyState.create(text("noTasks"), text("tasksHint")));
        table.setMinHeight(80);
        table.setPrefHeight(185);
        VBox.setVgrow(table, Priority.ALWAYS);
        logs.getStyleClass().add("mono");
        logs.setPrefRowCount(5);
        logs.setMinHeight(78);
        logs.setPrefHeight(120);
        logs.setEditable(false);
        logs.setWrapText(true);
        progress.setPrefWidth(120);
        cancel.setDisable(true);
        Button refresh = new Button(Messages.get("common.refresh"), EasyIcons.refresh());
        refresh.setOnAction(event -> refresh());
        table.getSelectionModel().selectedItemProperty().addListener((obs, old, item) -> show(item));
        VBox content = new VBox(10, row(label(text("recentTasks"), "section-header"), space(), refresh, cancel),
                table, row(label(text("taskLog"), "section-header"), taskId, space(), progress), logs);
        Tab tab = McpDialog.tab("tasks", EasyIcons.terminal(), content);
        Timeline timer = new Timeline(new KeyFrame(Duration.seconds(2), event -> refresh()));
        timer.setCycleCount(Timeline.INDEFINITE);
        tab.setOnSelectionChanged(event -> {
            if (tab.isSelected()) {
                refresh();
                timer.play();
            } else timer.stop();
        });
        owner.addEventHandler(WindowEvent.WINDOW_HIDDEN, event -> timer.stop());
        return tab;
    }

    private void refresh() {
        WorkflowTasks tasks = service.tasks();
        List<Map<String, Object>> snapshot = tasks == null ? List.of() : tasks.all();
        if (table.getItems().equals(snapshot)) return;
        var selected = table.getSelectionModel().getSelectedItem();
        table.getItems().setAll(snapshot);
        table.sort();
        if (selected != null) {
            table.getItems().stream().filter(item -> item.get("taskId").equals(selected.get("taskId")))
                    .findFirst().ifPresent(table.getSelectionModel()::select);
        } else if (!snapshot.isEmpty()) table.getSelectionModel().selectFirst();
    }

    private void show(Map<String, Object> item) {
        cancel.setDisable(item == null || !Set.of("QUEUED", "RUNNING", "WAITING_APPROVAL").contains(item.get("status")));
        taskId.setText(item == null ? "" : item.get("taskId").toString());
        progress.setProgress(item == null ? 0 : (int) item.get("progress") / 100.0);
        String lines = item == null ? "" : ((List<?>) item.get("logs")).stream()
                .map(Object::toString).collect(Collectors.joining("\n"));
        logs.setText(lines);
        logs.positionCaret(lines.length());
    }

    private void cancelSelected() {
        var item = table.getSelectionModel().getSelectedItem();
        if (item == null) return;
        String id = item.get("taskId").toString();
        if (!EasyConfirmDialog.confirmDanger(owner, text("cancelTask"), id, text("cancelHint"), text("cancelTask"))) return;
        WorkflowTasks tasks = service.tasks();
        if (tasks == null || !tasks.cancel(id)) EasyToast.error(owner, text("cancelFailed"));
        refresh();
    }
}
