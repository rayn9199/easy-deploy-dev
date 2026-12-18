package com.easy.deploy.ui.component.menu.backup;

import com.easy.deploy.ui.theme.EasyTheme;

import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.core.util.LocalUserResolver;
import com.easy.deploy.core.deploy.bean.EasyBackupTask;
import com.easy.deploy.core.deploy.manager.backup.EasyBackupManager;
import com.easy.deploy.ui.component.common.EasyTableStyles;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Modality;
import javafx.stage.Stage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * 备份管理菜单
 * 提供查看发布记录、回退发布文件等功能
 */
public class EasyBackupMenu {
    
    private static final Logger log = LoggerFactory.getLogger(EasyBackupMenu.class);
    
    private final Stage ownerStage;
    private final EasyBackupManager backupManager;
    
    private TableView<EasyBackupTask> tableView;
    private ObservableList<EasyBackupTask> backupTaskList;
    private List<EasyBackupTask> allBackups;
    private String currentFilter = "";
    private ListView<GroupItem> groupListView;
    private String hostFilter;
    private ScrollPane detailsScroll;
    private VBox detailsPane;
    private Label currentUserLabel;
    private Label loadedCountLabel;
    private Label tasksFooterLabel;
    
    public EasyBackupMenu(Stage ownerStage) {
        this.ownerStage = ownerStage;
        // 通过Spring上下文获取备份管理器实例
        this.backupManager = com.easy.deploy.util.SpringContextUtil.getBean(EasyBackupManager.class);
    }
    
    /**
     * 弹出备份管理界面（设计：1120×680，服务器分组 / 备份任务 / 详情三栏）
     */
    public void popupBackupMenu() {
        // 创建新的窗口
        Stage backupStage = new Stage();
        backupStage.setTitle(Messages.get("backup.ui.title"));
        backupStage.initModality(Modality.WINDOW_MODAL);
        backupStage.initOwner(ownerStage);
        backupStage.initStyle(javafx.stage.StageStyle.UNDECORATED);
        backupStage.setMinWidth(900);
        backupStage.setMinHeight(560);

        // 头部：标题 + 说明 + 关闭按钮
        Label titleLabel = new Label(Messages.get("backup.ui.title"));
        titleLabel.getStyleClass().add("section-header");
        Label scopeLabel = new Label(Messages.get("backup.ui.scope"));
        scopeLabel.getStyleClass().add("section-count");
        Button headerCloseButton = new Button();
        headerCloseButton.setGraphic(com.easy.deploy.ui.component.common.EasyIcons.close());
        headerCloseButton.getStyleClass().add("window-button");
        headerCloseButton.setAccessibleText(Messages.get("common.close"));
        headerCloseButton.setTooltip(new Tooltip(Messages.get("common.close")));
        headerCloseButton.setOnAction(event -> backupStage.close());
        Region headerSpacer = new Region();
        HBox.setHgrow(headerSpacer, Priority.ALWAYS);
        HBox header = new HBox(10, titleLabel, scopeLabel, headerSpacer, headerCloseButton);
        header.setAlignment(Pos.CENTER_LEFT);
        header.getStyleClass().add("dialog-header");

        // 左栏：服务器分组（全部 + 每台服务器计数）+ 保留策略说明
        Label groupTitle = new Label(Messages.get("backup.ui.hostGroup"));
        groupTitle.getStyleClass().add("section-header");
        HBox groupTitleRow = new HBox(groupTitle);
        groupTitleRow.setPadding(new Insets(4, 16, 8, 16));
        TextField filterField = new TextField();
        filterField.setPromptText(Messages.get("backup.ui.filterPrompt"));
        filterField.textProperty().addListener((obs, oldValue, newValue) -> {
            currentFilter = newValue == null ? "" : newValue;
            renderTasks();
        });
        groupListView = new ListView<>();
        groupListView.getStyleClass().add("environment-list");
        groupListView.setCellFactory(list -> new ListCell<>() {
            @Override
            protected void updateItem(GroupItem item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setGraphic(null);
                    return;
                }
                String[] parts = item.label.split(" · ");
                Label name = new Label(parts[0]);
                Region spacer = new Region();
                HBox.setHgrow(spacer, Priority.ALWAYS);
                Label count = new Label(parts.length > 1 ? parts[parts.length - 1] : "");
                count.getStyleClass().add("section-count");
                HBox content = new HBox(8, name, spacer, count);
                content.setAlignment(Pos.CENTER_LEFT);
                setText(null);
                setGraphic(content);
            }
        });
        groupListView.getSelectionModel().selectedItemProperty().addListener((obs, oldValue, newValue) -> {
            GroupItem selected = groupListView.getSelectionModel().getSelectedItem();
            hostFilter = selected == null ? null : selected.key;
            renderTasks();
        });
        Label retentionLabel = new Label(Messages.get("backup.ui.retention"));
        retentionLabel.getStyleClass().add("field-hint");
        retentionLabel.setWrapText(true);
        retentionLabel.setMinHeight(32);
        currentUserLabel = new Label();
        currentUserLabel.getStyleClass().add("field-hint");
        loadedCountLabel = new Label();
        loadedCountLabel.getStyleClass().add("field-hint");
        VBox.setMargin(filterField, new Insets(0, 16, 12, 16));
        VBox.setMargin(retentionLabel, new Insets(0, 16, 0, 16));
        VBox.setMargin(currentUserLabel, new Insets(0, 16, 0, 16));
        VBox.setMargin(loadedCountLabel, new Insets(0, 16, 12, 16));
        VBox groupPane = new VBox(10, groupTitleRow, filterField, groupListView, retentionLabel,
                currentUserLabel, loadedCountLabel);
        groupPane.getStyleClass().add("card");
        groupPane.setPrefWidth(192);
        groupPane.setMinWidth(192);
        groupPane.setMaxWidth(192);
        VBox.setVgrow(groupListView, Priority.ALWAYS);

        // 中栏：备份任务表格
        Label tasksTitle = new Label(Messages.get("backup.ui.list"));
        tasksTitle.getStyleClass().add("section-header");
        Button refreshButton = new Button(Messages.get("common.refresh"));
        refreshButton.getStyleClass().add(EasyTheme.BTN_SECONDARY);
        refreshButton.getStyleClass().add(EasyTheme.BTN_COMPACT);
        refreshButton.setOnAction(event -> loadBackupData());
        Region tasksSpacer = new Region();
        HBox.setHgrow(tasksSpacer, Priority.ALWAYS);
        HBox tasksHeader = new HBox(10, tasksTitle, tasksSpacer, refreshButton);
        tasksHeader.setAlignment(Pos.CENTER_LEFT);
        tasksHeader.getStyleClass().add("card-header");

        tableView = new TableView<>();
        tableView.getStyleClass().add("host-table");
        tableView.setPlaceholder(new Label(Messages.get("backup.ui.list.empty")));
        TableColumn<EasyBackupTask, String> taskIdCol = new TableColumn<>(Messages.get("backup.ui.column.taskId"));
        taskIdCol.setMinWidth(100);
        taskIdCol.setCellValueFactory(cellData ->
            new javafx.beans.property.SimpleStringProperty(cellData.getValue().getTaskId()));
        taskIdCol.setCellFactory(EasyTableStyles.createEllipsisCellFactory(true));

        TableColumn<EasyBackupTask, String> backupTimeCol = new TableColumn<>(Messages.get("backup.ui.column.backupTime"));
        backupTimeCol.setMinWidth(144);
        backupTimeCol.setCellValueFactory(cellData -> {
            String backupTime = cellData.getValue().getBackupTime();
            return new javafx.beans.property.SimpleStringProperty(formatBackupTime(backupTime));
        });

        TableColumn<EasyBackupTask, String> hostInfoCol = new TableColumn<>(Messages.get("backup.ui.column.host"));
        hostInfoCol.setMinWidth(110);
        hostInfoCol.setCellValueFactory(cellData -> {
            if (cellData.getValue().getHostInfo() != null) {
                String displayName = cellData.getValue().getHostInfo().getDisplayName();
                String ip = cellData.getValue().getHostInfo().getIp();
                String info = displayName != null && !"null".equals(displayName) && !displayName.isBlank()
                        ? displayName : ip;
                return new javafx.beans.property.SimpleStringProperty(info);
            }
            return new javafx.beans.property.SimpleStringProperty(Messages.get("backup.ui.unknown"));
        });

        TableColumn<EasyBackupTask, String> fileCountCol = new TableColumn<>(Messages.get("backup.ui.column.fileCount"));
        fileCountCol.setMinWidth(70);
        fileCountCol.setCellValueFactory(cellData -> {
            int count = cellData.getValue().getBackupFileList() != null ?
                cellData.getValue().getBackupFileList().size() : 0;
            return new javafx.beans.property.SimpleStringProperty(String.valueOf(count));
        });
        fileCountCol.setPrefWidth(76);

        tableView.getColumns().addAll(taskIdCol, backupTimeCol, hostInfoCol, fileCountCol);
        EasyTableStyles.fitScrollableColumns(tableView);
        tableView.getSelectionModel().selectedItemProperty().addListener((obs, oldValue, newValue) -> updateDetails(newValue));
        tableView.setRowFactory(tv -> {
            TableRow<EasyBackupTask> row = new TableRow<>();
            row.setOnMouseClicked(event -> {
                if (event.getClickCount() == 2 && (!row.isEmpty())) {
                    showBackupDetails(row.getItem(), backupStage);
                }
            });
            return row;
        });
        tasksFooterLabel = new Label();
        tasksFooterLabel.getStyleClass().add("field-hint");
        VBox.setVgrow(tableView, Priority.ALWAYS);
        HBox tasksFooter = new HBox(tasksFooterLabel);
        tasksFooter.setAlignment(Pos.CENTER_LEFT);
        tasksFooter.getStyleClass().add("card-footer");
        VBox tasksPane = new VBox(tasksHeader, tableView, tasksFooter);
        tasksPane.getStyleClass().add("card");

        // 右栏：备份详情与影响文件
        detailsScroll = new ScrollPane();
        detailsPane = new VBox(10);
        detailsPane.setPadding(new Insets(16));
        detailsScroll.setContent(detailsPane);
        detailsScroll.getStyleClass().addAll("card", "details-scroll");
        detailsScroll.setFitToWidth(true);
        detailsScroll.setPrefWidth(364);
        detailsScroll.setMinWidth(320);
        detailsScroll.setMaxWidth(364);
        detailsPane.minHeightProperty().bind(detailsScroll.heightProperty().subtract(2));
        detailsScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        updateDetails(null);

        // 底部：回滚确认说明 + 关闭
        Label confirmNote = new Label(Messages.get("backup.ui.confirmNote"));
        confirmNote.getStyleClass().add("field-hint");
        Region bottomSpacer = new Region();
        HBox.setHgrow(bottomSpacer, Priority.ALWAYS);
        Button closeButton = new Button(Messages.get("common.close"));
        closeButton.setCancelButton(true);
        closeButton.setOnAction(event -> backupStage.close());
        HBox bottomBar = new HBox(10, confirmNote, bottomSpacer, closeButton);
        bottomBar.setAlignment(Pos.CENTER_LEFT);
        bottomBar.getStyleClass().add("dialog-footer");

        BorderPane root = new BorderPane();
        root.getStyleClass().add("dialog-root");
        root.setTop(header);
        root.setLeft(groupPane);
        root.setCenter(tasksPane);
        root.setRight(detailsScroll);
        root.setBottom(bottomBar);
        BorderPane.setMargin(root.getLeft(), new Insets(12, 6, 12, 16));
        BorderPane.setMargin(root.getCenter(), new Insets(12, 6, 12, 6));
        BorderPane.setMargin(root.getRight(), new Insets(12, 16, 12, 6));

        loadBackupData();

        com.easy.deploy.ui.component.common.WindowChrome.install(backupStage, root, header, 1120, 680);
        backupStage.show();
    }

    /** 服务器分组条目 */
    private static class GroupItem {
        private final String key;
        private final String label;

        GroupItem(String key, String label) {
            this.key = key;
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    /** 按主机分组与关键字过滤渲染任务表格 */
    private void renderTasks() {
        String query = currentFilter == null ? "" : currentFilter.trim().toLowerCase();
        List<EasyBackupTask> source = allBackups == null ? List.of() : allBackups;
        List<EasyBackupTask> filtered = source.stream()
                .filter(task -> hostFilter == null || hostKeyOf(task).equals(hostFilter))
                .filter(task -> query.isEmpty() || matches(task, query))
                .toList();
        backupTaskList = FXCollections.observableArrayList(filtered);
        tableView.setItems(backupTaskList);
        if (!backupTaskList.isEmpty() && !backupTaskList.contains(tableView.getSelectionModel().getSelectedItem())) {
            tableView.getSelectionModel().select(0);
        }
        tasksFooterLabel.setText(Messages.get("backup.ui.tasksFooter", filtered.size()));
        if (!query.isEmpty() && filtered.isEmpty()) {
            tableView.setPlaceholder(new Label(Messages.get("backup.ui.filterEmpty")));
        } else {
            tableView.setPlaceholder(new Label(Messages.get("backup.ui.list.empty")));
        }
    }

    /** 按任务重建服务器分组列表（全部备份 + 每台服务器计数） */
    private void updateGroupList() {
        java.util.Map<String, Integer> counts = new java.util.LinkedHashMap<>();
        List<EasyBackupTask> source = allBackups == null ? List.of() : allBackups;
        for (EasyBackupTask task : source) {
            counts.merge(hostKeyOf(task), 1, Integer::sum);
        }
        ObservableList<GroupItem> items = FXCollections.observableArrayList();
        items.add(new GroupItem(null, Messages.get("backup.ui.allGroup", source.size())));
        for (java.util.Map.Entry<String, Integer> entry : counts.entrySet()) {
            items.add(new GroupItem(entry.getKey(), entry.getKey() + " · " + entry.getValue()));
        }
        groupListView.setItems(items);
        groupListView.getSelectionModel().select(0);
    }

    private static String hostKeyOf(EasyBackupTask task) {
        if (task.getHostInfo() == null) {
            return "";
        }
        String name = task.getHostInfo().getDisplayName();
        if (name != null && !"null".equals(name) && !name.isBlank()) {
            return name;
        }
        return task.getHostInfo().getIp() + ":" + task.getHostInfo().getPort();
    }

    /** 右栏详情：基本信息 + 影响文件标签 + 回滚入口 */
    private void updateDetails(EasyBackupTask task) {
        detailsPane.getChildren().clear();
        if (task == null) {
            Label title = new Label(Messages.get("backup.ui.details.title"));
            title.getStyleClass().add("section-header");
            Label hint = new Label(Messages.get("backup.ui.details.empty"));
            hint.setWrapText(true);
            hint.getStyleClass().add("field-hint");
            detailsPane.getChildren().addAll(title, hint);
            return;
        }
        int fileCount = task.getBackupFileList() == null ? 0 : task.getBackupFileList().size();
        Label title = new Label("B-" + task.getTaskId());
        title.getStyleClass().add("section-header");
        Label countTag = new Label(Messages.get("backup.ui.details.files", fileCount));
        countTag.getStyleClass().addAll("tag", "info");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox titleRow = new HBox(8, title, spacer, countTag);
        titleRow.setAlignment(Pos.CENTER_LEFT);
        detailsPane.getChildren().add(titleRow);

        GridPane grid = new GridPane();
        grid.setHgap(8);
        grid.setVgap(8);
        int row = 0;
        row = addDetail(grid, row, Messages.get("backup.ui.details.host"), hostKeyOf(task));
        String address = task.getHostInfo() == null ? ""
                : task.getHostInfo().getIp() + ":" + task.getHostInfo().getPort();
        row = addDetail(grid, row, Messages.get("backup.ui.details.address"), address);
        addDetail(grid, row, Messages.get("backup.ui.details.time"), formatBackupTime(task.getBackupTime()));
        detailsPane.getChildren().add(grid);

        // 影响文件：覆盖（警告） / 删除（错误）标签
        Label impactTitle = new Label(Messages.get("backup.ui.details.impactTitle"));
        impactTitle.getStyleClass().add("form-section");
        detailsPane.getChildren().add(impactTitle);
        boolean hasDeleteNew = false;
        if (task.getBackupFileList() != null) {
            for (com.easy.deploy.core.deploy.bean.EasyBackupFile file : task.getBackupFileList()) {
                Label path = new Label(file.getSourcePath());
                path.getStyleClass().add("mono");
                Label tag = new Label(Messages.get(file.isNew()
                        ? "backup.ui.impact.deleteNew" : "backup.ui.impact.overwrite"));
                tag.getStyleClass().addAll("tag", file.isNew() ? "error" : "warning");
                Region rowSpacer = new Region();
                HBox.setHgrow(rowSpacer, Priority.ALWAYS);
                HBox fileRow = new HBox(8, path, rowSpacer, tag);
                fileRow.setAlignment(Pos.CENTER_LEFT);
                detailsPane.getChildren().add(fileRow);
                if (file.isNew()) {
                    hasDeleteNew = true;
                }
            }
        }
        if (hasDeleteNew) {
            Label warning = new Label(Messages.get("backup.ui.details.warning"));
            warning.setWrapText(true);
            warning.getStyleClass().addAll("status-box", "warning");
            warning.setMaxWidth(Double.MAX_VALUE);
            detailsPane.getChildren().add(warning);
        }

        // 查看差异并选择回滚（主按钮）
        Button reviewButton = new Button(Messages.get("backup.ui.details.reviewRollback"));
        reviewButton.getStyleClass().add(EasyTheme.BTN_PRIMARY);
        reviewButton.setMaxWidth(Double.MAX_VALUE);
        reviewButton.setDisable(fileCount == 0);
        reviewButton.setOnAction(event -> {
            RollbackImpact impact = RollbackImpact.of(task);
            Stage parentStage = (Stage) detailsPane.getScene().getWindow();
            java.util.List<String> selectedPaths = chooseFilesToRestore(impact, parentStage);
            if (selectedPaths == null || selectedPaths.isEmpty()) {
                return;
            }
            Boolean backupBeforeRestore = confirmRestore(task, impact, selectedPaths, parentStage);
            if (backupBeforeRestore == null) {
                return;
            }
            executeRestore(task.getTaskId(), selectedPaths, backupBeforeRestore, parentStage);
        });
        detailsPane.getChildren().add(reviewButton);
    }

    private int addDetail(GridPane grid, int row, String labelText, String value) {
        Label label = new Label(labelText);
        label.getStyleClass().add("field-hint");
        Label valueLabel = new Label(value == null || value.isBlank() ? "—" : value);
        valueLabel.setWrapText(true);
        grid.add(label, 0, row);
        grid.add(valueLabel, 1, row);
        return row + 1;
    }
    
    /**
     * 文件勾选条目
     */
    private static class FileSelection {
        private final String path;
        private final RollbackImpact.Type type;
        private final javafx.beans.property.BooleanProperty selected =
                new javafx.beans.property.SimpleBooleanProperty(true);

        FileSelection(String path, RollbackImpact.Type type) {
            this.path = path;
            this.type = type;
        }

        String typeText() {
            return Messages.get(type == RollbackImpact.Type.DELETE_NEW_FILE
                    ? "backup.ui.impact.deleteNew" : "backup.ui.impact.overwrite");
        }
    }

    /**
     * 选择要回滚的文件（默认全选），未选择任何文件时禁用确认。取消返回null
     */
    private List<String> chooseFilesToRestore(RollbackImpact impact, Stage parentStage) {
        List<RollbackImpact.Item> items = impact.getItems();
        if (items.isEmpty()) {
            return new java.util.ArrayList<>();
        }
        Stage selectStage = new Stage();
        selectStage.setTitle(Messages.get("backup.ui.selectFilesTitle"));
        selectStage.initModality(Modality.WINDOW_MODAL);
        selectStage.initOwner(parentStage);

        ObservableList<FileSelection> selections = FXCollections.observableArrayList();
        for (RollbackImpact.Item item : items) {
            selections.add(new FileSelection(item.path(), item.type()));
        }

        TableView<FileSelection> table = new TableView<>(selections);
        table.setPrefHeight(300);
        TableColumn<FileSelection, Boolean> checkCol = new TableColumn<>(Messages.get("backup.ui.column.select"));
        checkCol.setMinWidth(66);
        checkCol.setCellValueFactory(c -> c.getValue().selected);
        checkCol.setCellFactory(javafx.scene.control.cell.CheckBoxTableCell.forTableColumn(checkCol));
        checkCol.setEditable(true);
        TableColumn<FileSelection, String> pathCol = new TableColumn<>(Messages.get("backup.ui.column.sourcePath"));
        pathCol.setMinWidth(220);
        pathCol.setCellValueFactory(c -> new javafx.beans.property.SimpleStringProperty(c.getValue().path));
        TableColumn<FileSelection, String> typeCol = new TableColumn<>(Messages.get("backup.ui.column.impact"));
        typeCol.setMinWidth(110);
        typeCol.setCellValueFactory(c -> new javafx.beans.property.SimpleStringProperty(c.getValue().typeText()));
        table.getColumns().addAll(checkCol, pathCol, typeCol);
        table.setEditable(true);
        EasyTableStyles.fitScrollableColumns(table);

        // 零选择时禁用确认按钮，并实时显示覆盖/删除影响统计
        Label impactLabel = new Label();
        Button okButton = new Button(Messages.get("common.ok"));
        javafx.beans.binding.BooleanBinding noSelection = javafx.beans.binding.Bindings.createBooleanBinding(
                () -> selections.stream().noneMatch(item -> item.selected.get()),
                selections.stream().map(item -> (javafx.beans.Observable) item.selected).toArray(javafx.beans.Observable[]::new));
        okButton.disableProperty().bind(noSelection);
        Runnable refreshImpactLabel = () -> impactLabel.setText(Messages.get("backup.ui.impactSummary",
                selections.stream().filter(item -> item.selected.get() && item.type == RollbackImpact.Type.OVERWRITE).count(),
                selections.stream().filter(item -> item.selected.get() && item.type == RollbackImpact.Type.DELETE_NEW_FILE).count()));
        for (FileSelection item : selections) {
            item.selected.addListener((obs, oldValue, newValue) -> refreshImpactLabel.run());
        }
        refreshImpactLabel.run();

        boolean[] confirmed = {false};
        okButton.setOnAction(e -> {
            confirmed[0] = true;
            selectStage.close();
        });
        Button cancelButton = new Button(Messages.get("common.cancel"));
        cancelButton.setCancelButton(true);
        cancelButton.setOnAction(e -> selectStage.close());
        HBox buttonBox = new HBox(10, impactLabel, new Region(), okButton, cancelButton);
        HBox.setHgrow(buttonBox.getChildren().get(1), Priority.ALWAYS);
        buttonBox.setAlignment(javafx.geometry.Pos.CENTER_RIGHT);

        VBox layout = new VBox(10, new Label(Messages.get("backup.ui.selectFiles")), table, buttonBox);
        layout.setPadding(new Insets(15));
        com.easy.deploy.ui.component.common.WindowChrome.installWithHeader(selectStage, layout, 760, 460);
        selectStage.showAndWait();

        if (!confirmed[0]) {
            return null;
        }
        List<String> result = new java.util.ArrayList<>();
        for (FileSelection item : selections) {
            if (item.selected.get()) {
                result.add(item.path);
            }
        }
        return result;
    }

    /**
     * 回滚最终确认：目标服务器、备份任务、覆盖数与删除数分别列出，可选择回滚前创建新备份。
     * 返回null表示取消。
     */
    private Boolean confirmRestore(EasyBackupTask task, RollbackImpact impact, List<String> selectedPaths,
                                   Stage parentStage) {
        Stage confirmStage = new Stage();
        confirmStage.setTitle(Messages.get("backup.ui.confirmTitle"));
        confirmStage.initModality(Modality.WINDOW_MODAL);
        confirmStage.initOwner(parentStage);

        String hostInfo = task.getHostInfo() != null
                ? (task.getHostInfo().getDisplayName() != null && !"null".equals(task.getHostInfo().getDisplayName())
                        && !task.getHostInfo().getDisplayName().isBlank()
                        ? task.getHostInfo().getDisplayName() : task.getHostInfo().getIp())
                : Messages.get("backup.ui.unknown");
        Label summary = new Label(Messages.get("backup.ui.confirmDetail",
                hostInfo, task.getTaskId(),
                impact.overwriteCountOf(selectedPaths), impact.deleteNewFileCountOf(selectedPaths)));
        summary.setWrapText(true);

        CheckBox backupCheck = new CheckBox(Messages.get("backup.ui.createBackup"));
        backupCheck.setSelected(false);

        Boolean[] result = {null};
        Button confirmButton = new Button(Messages.get("backup.ui.restore"));
        Button cancelButton = new Button(Messages.get("common.cancel"));
        // 危险操作：默认焦点在取消按钮
        cancelButton.setDefaultButton(true);
        confirmButton.setOnAction(e -> {
            result[0] = backupCheck.isSelected();
            confirmStage.close();
        });
        cancelButton.setCancelButton(true);
        cancelButton.setOnAction(e -> confirmStage.close());
        HBox buttonBox = new HBox(10, cancelButton, confirmButton);
        buttonBox.setAlignment(javafx.geometry.Pos.CENTER_RIGHT);

        VBox layout = new VBox(12, summary, backupCheck, buttonBox);
        layout.setPadding(new Insets(18));
        com.easy.deploy.ui.component.common.WindowChrome.installWithHeader(confirmStage, layout, 520, 220);
        confirmStage.showAndWait();
        return result[0];
    }

    /**
     * 后台执行回滚：显示逐文件进度，结束后按文件展示结果，失败文件可单独重试
     */
    private void executeRestore(String taskId, List<String> selectedPaths, boolean backupBeforeRestore,
                                Stage parentStage) {
        log.info(Messages.log("backup.ui.log.restoreStart"), taskId);
        Stage progressStage = new Stage();
        progressStage.setTitle(Messages.get("backup.ui.progressTitle"));
        progressStage.initModality(Modality.WINDOW_MODAL);
        progressStage.initOwner(parentStage);
        Label progressLabel = new Label(Messages.get("backup.ui.progressStart"));
        progressLabel.setWrapText(true);
        ProgressIndicator indicator = new ProgressIndicator();
        VBox progressLayout = new VBox(12, indicator, progressLabel);
        progressLayout.setPadding(new Insets(18));
        progressLayout.setAlignment(javafx.geometry.Pos.CENTER);
        com.easy.deploy.ui.component.common.WindowChrome.installWithHeader(progressStage, progressLayout, 460, 140);
        progressStage.show();

        Thread thread = new Thread(() -> {
            try {
                EasyBackupManager.RestoreResult resultObj = backupManager.restore(taskId, selectedPaths,
                        backupBeforeRestore,
                        path -> javafx.application.Platform.runLater(
                                () -> progressLabel.setText(Messages.get("backup.ui.progressCurrent", path))));
                javafx.application.Platform.runLater(() -> {
                    progressStage.close();
                    showRestoreResult(taskId, resultObj, backupBeforeRestore, parentStage);
                });
            } catch (Exception e) {
                log.error(Messages.log("backup.ui.log.restoreFailed"), e.getMessage(), e);
                javafx.application.Platform.runLater(() -> {
                    progressStage.close();
                    showAlert(Alert.AlertType.ERROR, Messages.get("common.error"), Messages.get("backup.ui.restoreFailed", e.getMessage()));
                });
            }
        });
        thread.setDaemon(true);
        thread.start();
    }

    /**
     * 展示回滚结果：逐文件列出成功/失败与原因，失败文件可单独重试，已成功文件保持原结果
     */
    private void showRestoreResult(String taskId, EasyBackupManager.RestoreResult resultObj,
                                   boolean backupBeforeRestore, Stage parentStage) {
        Stage resultStage = new Stage();
        resultStage.setTitle(resultObj.isSuccess()
                ? Messages.get("common.success") : Messages.get("backup.ui.partialTitle"));
        resultStage.initModality(Modality.WINDOW_MODAL);
        resultStage.initOwner(parentStage);

        TableView<FileResult> resultTable = new TableView<>();
        resultTable.setPrefHeight(260);
        TableColumn<FileResult, String> fileCol = new TableColumn<>(Messages.get("backup.ui.column.sourcePath"));
        fileCol.setMinWidth(180);
        fileCol.setCellValueFactory(c -> new javafx.beans.property.SimpleStringProperty(c.getValue().path));
        TableColumn<FileResult, String> stateCol = new TableColumn<>(Messages.get("backup.ui.column.result"));
        stateCol.setMinWidth(76);
        stateCol.setCellValueFactory(c -> new javafx.beans.property.SimpleStringProperty(
                Messages.get(c.getValue().success ? "backup.ui.resultState.success" : "backup.ui.resultState.failed")));
        TableColumn<FileResult, String> reasonCol = new TableColumn<>(Messages.get("backup.ui.column.reason"));
        reasonCol.setMinWidth(150);
        reasonCol.setCellValueFactory(c -> new javafx.beans.property.SimpleStringProperty(
                c.getValue().reason != null ? c.getValue().reason : ""));
        resultTable.getColumns().addAll(fileCol, stateCol, reasonCol);
        EasyTableStyles.fitScrollableColumns(resultTable);

        ObservableList<FileResult> rows = FXCollections.observableArrayList();
        for (String file : resultObj.getSuccessFiles()) {
            rows.add(new FileResult(file, true, null));
        }
        for (String file : resultObj.getFailedFiles()) {
            rows.add(new FileResult(file, false, resultObj.reasonOf(file)));
        }
        resultTable.setItems(rows);

        Label summary = new Label(resultObj.isSuccess()
                ? Messages.get("backup.ui.restoredFiles", resultObj.getSuccessFiles().size())
                : Messages.get("backup.ui.failedFiles", resultObj.getFailedFiles().size()));
        summary.setWrapText(true);

        Button closeButton = new Button(Messages.get("common.close"));
        closeButton.setOnAction(e -> resultStage.close());
        HBox buttonBox = new HBox(10);
        buttonBox.setAlignment(javafx.geometry.Pos.CENTER_RIGHT);
        if (!resultObj.getFailedFiles().isEmpty()) {
            Button retryButton = new Button(Messages.get("backup.ui.retryFailed", resultObj.getFailedFiles().size()));
            retryButton.setOnAction(e -> {
                resultStage.close();
                executeRetry(taskId, new java.util.ArrayList<>(resultObj.getFailedFiles()),
                        resultObj.getSuccessFiles(), backupBeforeRestore, parentStage);
            });
            buttonBox.getChildren().add(retryButton);
        }
        buttonBox.getChildren().add(closeButton);

        VBox layout = new VBox(10, summary, resultTable, buttonBox);
        layout.setPadding(new Insets(15));
        com.easy.deploy.ui.component.common.WindowChrome.installWithHeader(resultStage, layout, 760, 420);
        resultStage.show();
    }

    /**
     * 失败文件重试：仅重试失败文件，已成功文件保持原结果，最终合并展示
     */
    private void executeRetry(String taskId, List<String> failedPaths, List<String> previousSuccess,
                              boolean backupBeforeRestore, Stage parentStage) {
        Stage progressStage = new Stage();
        progressStage.setTitle(Messages.get("backup.ui.progressTitle"));
        progressStage.initModality(Modality.WINDOW_MODAL);
        progressStage.initOwner(parentStage);
        Label progressLabel = new Label(Messages.get("backup.ui.progressStart"));
        progressLabel.setWrapText(true);
        ProgressIndicator indicator = new ProgressIndicator();
        VBox progressLayout = new VBox(12, indicator, progressLabel);
        progressLayout.setPadding(new Insets(18));
        progressLayout.setAlignment(javafx.geometry.Pos.CENTER);
        com.easy.deploy.ui.component.common.WindowChrome.installWithHeader(progressStage, progressLayout, 460, 140);
        progressStage.show();

        Thread thread = new Thread(() -> {
            EasyBackupManager.RestoreResult retryResult = backupManager.restore(taskId, failedPaths,
                    backupBeforeRestore,
                    path -> javafx.application.Platform.runLater(
                            () -> progressLabel.setText(Messages.get("backup.ui.progressCurrent", path))));
            javafx.application.Platform.runLater(() -> {
                progressStage.close();
                List<String> mergedSuccess = new java.util.ArrayList<>(previousSuccess);
                mergedSuccess.addAll(retryResult.getSuccessFiles());
                EasyBackupManager.RestoreResult merged = new EasyBackupManager.RestoreResult(
                        retryResult.getFailedFiles().isEmpty(),
                        retryResult.getMessage(), retryResult.getFailedFiles(), mergedSuccess,
                        retryResult.getFailedReasons());
                showRestoreResult(taskId, merged, backupBeforeRestore, parentStage);
            });
        });
        thread.setDaemon(true);
        thread.start();
    }

    /**
     * 单个文件的回滚结果
     */
    private static class FileResult {
        private final String path;
        private final boolean success;
        private final String reason;

        FileResult(String path, boolean success, String reason) {
            this.path = path;
            this.success = success;
            this.reason = reason;
        }
    }

    /**
     * 加载备份数据
     */
    private void loadBackupData() {
        try {
            // 获取当前用户名
            // 与发布时写入备份记录的用户名规则一致（Windows USERNAME，macOS/Linux USER）
            String currentUser = LocalUserResolver.resolve("unknown");

            // 根据当前用户名查询备份任务
            allBackups = backupManager.queryTaskInfoByUser(currentUser);
            currentUserLabel.setText(Messages.get("backup.ui.currentUser", currentUser));
            loadedCountLabel.setText(Messages.get("backup.ui.loadedCount", allBackups.size()));
            updateGroupList();
            renderTasks();
        } catch (Exception e) {
            log.error(Messages.log("backup.ui.log.loadFailed"), e.getMessage(), e);
            showAlert(Alert.AlertType.ERROR, Messages.get("common.error"), Messages.get("backup.ui.loadFailed", e.getMessage()));
        }
    }

    private static boolean matches(EasyBackupTask task, String query) {
        if (task.getTaskId() != null && task.getTaskId().toLowerCase().contains(query)) {
            return true;
        }
        if (task.getHostInfo() != null) {
            String host = (String.valueOf(task.getHostInfo().getDisplayName()) + ' '
                    + task.getHostInfo().getIp() + ' ' + task.getHostInfo().getPort()).toLowerCase();
            if (host.contains(query)) {
                return true;
            }
        }
        if (task.getBackupFileList() != null) {
            for (com.easy.deploy.core.deploy.bean.EasyBackupFile file : task.getBackupFileList()) {
                if (file.getSourcePath() != null && file.getSourcePath().toLowerCase().contains(query)) {
                    return true;
                }
            }
        }
        return false;
    }
    
    /**
     * 显示备份详情
     */
    private void showBackupDetails(EasyBackupTask task, Stage parentStage) {
        Stage detailStage = new Stage();
        detailStage.setTitle(Messages.get("backup.ui.detailTitle", task.getTaskId()));
        detailStage.initModality(Modality.WINDOW_MODAL);
        detailStage.initOwner(parentStage);
        
        VBox layout = new VBox(10);
        layout.setPadding(new Insets(20));
        
        // 显示基本信息
        TextArea infoArea = new TextArea();
        infoArea.setEditable(false);
        infoArea.setWrapText(true);
        infoArea.setMaxHeight(150);
        
        StringBuilder info = new StringBuilder();
        info.append(Messages.get("backup.ui.detail.taskId", task.getTaskId())).append("\n");
        info.append(Messages.get("backup.ui.detail.backupTime", formatBackupTime(task.getBackupTime()))).append("\n");
        if (task.getHostInfo() != null) {
            info.append(Messages.get("backup.ui.detail.host", task.getHostInfo().getDisplayName())).append("\n");
            info.append(Messages.get("backup.ui.detail.ip", task.getHostInfo().getIp())).append("\n");
            info.append(Messages.get("backup.ui.detail.port", task.getHostInfo().getPort())).append("\n");
        }
        info.append(Messages.get("backup.ui.detail.fileCount", task.getBackupFileList() != null ?
            task.getBackupFileList().size() : 0)).append("\n");
        
        infoArea.setText(info.toString());
        
        // 创建文件列表表格
        TableView<com.easy.deploy.core.deploy.bean.EasyBackupFile> fileTable = 
            new TableView<>();
        fileTable.setPrefHeight(300);
        
        TableColumn<com.easy.deploy.core.deploy.bean.EasyBackupFile, String> sourceCol = 
            new TableColumn<>(Messages.get("backup.ui.column.sourcePath"));
        sourceCol.setCellValueFactory(cellData -> 
            new javafx.beans.property.SimpleStringProperty(cellData.getValue().getSourcePath()));
        
        TableColumn<com.easy.deploy.core.deploy.bean.EasyBackupFile, String> backupCol = 
            new TableColumn<>(Messages.get("backup.ui.column.backupPath"));
        backupCol.setCellValueFactory(cellData -> 
            new javafx.beans.property.SimpleStringProperty(cellData.getValue().getBackupPath()));
        
        TableColumn<com.easy.deploy.core.deploy.bean.EasyBackupFile, String> timeCol =
            new TableColumn<>(Messages.get("backup.ui.column.backupTime"));
        timeCol.setCellValueFactory(cellData ->
            new javafx.beans.property.SimpleStringProperty(formatBackupTime(cellData.getValue().getBackupTime())));
        
        fileTable.getColumns().addAll(sourceCol, backupCol, timeCol);
        
        if (task.getBackupFileList() != null) {
            fileTable.setItems(FXCollections.observableArrayList(task.getBackupFileList()));
        }
        
        Button closeButton = new Button(Messages.get("common.close"));
        closeButton.setOnAction(event -> detailStage.close());
        
        layout.getChildren().addAll(new Label(Messages.get("backup.ui.info")), infoArea, 
            new Label(Messages.get("backup.ui.fileList")), fileTable, closeButton);
        
        com.easy.deploy.ui.component.common.WindowChrome.installWithHeader(detailStage, layout, 800, 500);
        detailStage.show();
    }
    
    /**
     * 格式化备份时间
     * @param timestamp 时间戳字符串
     * @return 格式化后的时间字符串
     */
    private String formatBackupTime(String timestamp) {
        if (timestamp == null || timestamp.isEmpty()) {
            return "";
        }

        try {
            long time = Long.parseLong(timestamp);
            java.time.LocalDateTime dateTime = java.time.LocalDateTime.ofInstant(
                java.time.Instant.ofEpochMilli(time),
                java.time.ZoneId.systemDefault()
            );
            return dateTime.format(java.time.format.DateTimeFormatter.ofPattern(Messages.get("backup.ui.timeFormat")));
        } catch (NumberFormatException e) {
            log.warn(Messages.log("backup.ui.log.badTimestamp"), timestamp, e);
            return timestamp; // 如果解析失败，返回原始值
        }
    }

    /**
     * 显示提示信息
     */
    private void showAlert(Alert.AlertType alertType, String title, String message) {
        Alert alert = com.easy.deploy.ui.component.common.EasyAlert.create(alertType);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }
}