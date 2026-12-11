package com.easy.deploy.ui.component.menu.backup;

import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.core.util.LocalUserResolver;
import com.easy.deploy.core.deploy.bean.EasyBackupTask;
import com.easy.deploy.core.deploy.manager.backup.EasyBackupManager;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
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
    
    public EasyBackupMenu(Stage ownerStage) {
        this.ownerStage = ownerStage;
        // 通过Spring上下文获取备份管理器实例
        this.backupManager = com.easy.deploy.util.SpringContextUtil.getBean(EasyBackupManager.class);
    }
    
    /**
     * 弹出备份管理界面
     */
    public void popupBackupMenu() {
        // 创建新的窗口
        Stage backupStage = new Stage();
        backupStage.setTitle(Messages.get("backup.ui.title"));
        backupStage.initModality(Modality.WINDOW_MODAL);
        backupStage.initOwner(ownerStage);
        
        // 创建界面布局
        VBox layout = new VBox(10);
        layout.setPadding(new Insets(20));
        
        // 创建表格显示备份记录
        tableView = new TableView<>();
        tableView.setPrefHeight(400);
        
        // 创建列
        TableColumn<EasyBackupTask, String> taskIdCol = new TableColumn<>(Messages.get("backup.ui.column.taskId"));
        taskIdCol.setCellValueFactory(cellData -> 
            new javafx.beans.property.SimpleStringProperty(cellData.getValue().getTaskId()));
        
        TableColumn<EasyBackupTask, String> backupTimeCol = new TableColumn<>(Messages.get("backup.ui.column.backupTime"));
        backupTimeCol.setCellValueFactory(cellData -> {
            String backupTime = cellData.getValue().getBackupTime();
            return new javafx.beans.property.SimpleStringProperty(formatBackupTime(backupTime));
        });
        
        TableColumn<EasyBackupTask, String> hostInfoCol = new TableColumn<>(Messages.get("backup.ui.column.host"));
        hostInfoCol.setCellValueFactory(cellData -> {
            if (cellData.getValue().getHostInfo() != null) {
                String displayName = cellData.getValue().getHostInfo().getDisplayName();
                String ip = cellData.getValue().getHostInfo().getIp();
                String port = cellData.getValue().getHostInfo().getPort();
                String info = displayName != null ? displayName : ip;
                info += " (" + ip + ":" + port + ")";
                return new javafx.beans.property.SimpleStringProperty(info);
            }
            return new javafx.beans.property.SimpleStringProperty(Messages.get("backup.ui.unknown"));
        });
        
        TableColumn<EasyBackupTask, String> fileCountCol = new TableColumn<>(Messages.get("backup.ui.column.fileCount"));
        fileCountCol.setCellValueFactory(cellData -> {
            int count = cellData.getValue().getBackupFileList() != null ? 
                cellData.getValue().getBackupFileList().size() : 0;
            return new javafx.beans.property.SimpleStringProperty(String.valueOf(count));
        });
        
        tableView.getColumns().addAll(taskIdCol, backupTimeCol, hostInfoCol, fileCountCol);
        
        // 加载备份记录
        loadBackupData();
        
        // 创建按钮面板
        HBox buttonBox = new HBox(10);
        Button restoreButton = new Button(Messages.get("backup.ui.restore"));
        Button refreshButton = new Button(Messages.get("common.refresh"));
        Button closeButton = new Button(Messages.get("common.close"));
        
        buttonBox.getChildren().addAll(restoreButton, refreshButton, closeButton);
        
        // 添加组件到布局
        layout.getChildren().addAll(new Label(Messages.get("backup.ui.list")), tableView, buttonBox);
        
        // 回退按钮事件
        restoreButton.setOnAction(event -> {
            EasyBackupTask selectedTask = tableView.getSelectionModel().getSelectedItem();
            if (selectedTask == null) {
                showAlert(Alert.AlertType.WARNING, Messages.get("common.warning"), Messages.get("backup.ui.selectTask"));
                return;
            }
            // 选择要回滚的文件（默认全选，即整个任务回滚）
            List<String> selectedPaths = chooseFilesToRestore(selectedTask, backupStage);
            if (selectedPaths == null) {
                return;
            }
            Alert confirmAlert = new Alert(Alert.AlertType.CONFIRMATION);
            confirmAlert.setTitle(Messages.get("backup.ui.confirmTitle"));
            confirmAlert.setHeaderText(null);
            confirmAlert.setContentText(Messages.get("backup.ui.confirmPartial",
                    selectedPaths.size(), selectedTask.getTaskId()));

            var result = confirmAlert.showAndWait();
            if (result.isEmpty() || result.get() != ButtonType.OK) {
                return;
            }
            log.info(Messages.log("backup.ui.log.restoreStart"), selectedTask.getTaskId());
            restoreButton.setDisable(true);
            Thread thread = new Thread(() -> {
                try {
                    EasyBackupManager.RestoreResult resultObj = backupManager.restore(selectedTask.getTaskId(), selectedPaths);
                    javafx.application.Platform.runLater(() -> {
                        restoreButton.setDisable(false);
                        showRestoreResult(resultObj);
                    });
                } catch (Exception e) {
                    log.error(Messages.log("backup.ui.log.restoreFailed"), e.getMessage(), e);
                    javafx.application.Platform.runLater(() -> {
                        restoreButton.setDisable(false);
                        showAlert(Alert.AlertType.ERROR, Messages.get("common.error"), Messages.get("backup.ui.restoreFailed", e.getMessage()));
                    });
                }
            });
            thread.setDaemon(true);
            thread.start();
        });
        
        // 刷新按钮事件
        refreshButton.setOnAction(event -> {
            loadBackupData();
//            showAlert(Alert.AlertType.INFORMATION, "提示", "数据已刷新！");
        });
        
        // 关闭按钮事件
        closeButton.setOnAction(event -> backupStage.close());
        
        // 双击行事件 - 显示详细信息
        tableView.setRowFactory(tv -> {
            TableRow<EasyBackupTask> row = new TableRow<>();
            row.setOnMouseClicked(event -> {
                if (event.getClickCount() == 2 && (!row.isEmpty())) {
                    EasyBackupTask taskData = row.getItem();
                    showBackupDetails(taskData, backupStage);
                }
            });
            return row;
        });
        
        // 创建场景
        Scene scene = new Scene(layout, 900, 600);
        com.easy.deploy.ui.component.common.UiStyles.apply(scene);
        backupStage.setScene(scene);
        
        // 显示窗口
        backupStage.show();
    }
    
    /**
     * 文件勾选条目
     */
    private static class FileSelection {
        private final String path;
        private final javafx.beans.property.BooleanProperty selected =
                new javafx.beans.property.SimpleBooleanProperty(true);

        FileSelection(String path) {
            this.path = path;
        }

        @Override
        public String toString() {
            return path;
        }
    }

    /**
     * 选择要回滚的文件（默认全选）。返回选中的文件路径；取消返回null
     */
    private List<String> chooseFilesToRestore(EasyBackupTask task, Stage parentStage) {
        List<com.easy.deploy.core.deploy.bean.EasyBackupFile> files = task.getBackupFileList();
        if (files == null || files.isEmpty()) {
            return new java.util.ArrayList<>();
        }
        Stage selectStage = new Stage();
        selectStage.setTitle(Messages.get("backup.ui.selectFilesTitle"));
        selectStage.initModality(Modality.WINDOW_MODAL);
        selectStage.initOwner(parentStage);

        ObservableList<FileSelection> items = FXCollections.observableArrayList();
        for (com.easy.deploy.core.deploy.bean.EasyBackupFile file : files) {
            items.add(new FileSelection(file.getSourcePath()));
        }
        ListView<FileSelection> listView = new ListView<>(items);
        listView.setCellFactory(javafx.scene.control.cell.CheckBoxListCell.forListView(item -> item.selected));

        List<String> result = new java.util.ArrayList<>();
        boolean[] confirmed = {false};
        Button okButton = new Button(Messages.get("common.ok"));
        okButton.setOnAction(e -> {
            confirmed[0] = true;
            selectStage.close();
        });
        Button cancelButton = new Button(Messages.get("common.cancel"));
        cancelButton.setOnAction(e -> selectStage.close());
        HBox buttonBox = new HBox(10, okButton, cancelButton);
        buttonBox.setAlignment(javafx.geometry.Pos.CENTER_RIGHT);

        VBox layout = new VBox(10, new Label(Messages.get("backup.ui.selectFiles")), listView, buttonBox);
        layout.setPadding(new Insets(15));
        selectStage.setScene(new Scene(layout, 700, 400));
        com.easy.deploy.ui.component.common.UiStyles.apply(selectStage.getScene());
        selectStage.showAndWait();

        if (!confirmed[0]) {
            return null;
        }
        for (FileSelection item : items) {
            if (item.selected.get()) {
                result.add(item.path);
            }
        }
        return result;
    }

    /**
     * 展示回滚结果
     */
    private void showRestoreResult(EasyBackupManager.RestoreResult resultObj) {
        if (resultObj.isSuccess()) {
            StringBuilder successMsg = new StringBuilder(Messages.get("backup.ui.restoreDone")).append("\n\n");
            if (!resultObj.getSuccessFiles().isEmpty()) {
                successMsg.append(Messages.get("backup.ui.restoredFiles", resultObj.getSuccessFiles().size())).append("\n");
                for (String file : resultObj.getSuccessFiles()) {
                    successMsg.append("  - ").append(file).append("\n");
                }
            }
            showAlert(Alert.AlertType.INFORMATION, Messages.get("common.success"), successMsg.toString());
        } else {
            StringBuilder failMsg = new StringBuilder(Messages.get("backup.ui.restorePartial")).append("\n\n");
            if (!resultObj.getFailedFiles().isEmpty()) {
                failMsg.append(Messages.get("backup.ui.failedFiles", resultObj.getFailedFiles().size())).append("\n");
                for (String file : resultObj.getFailedFiles()) {
                    failMsg.append("  - ").append(file).append("\n");
                }
            }
            if (!resultObj.getSuccessFiles().isEmpty()) {
                failMsg.append("\n").append(Messages.get("backup.ui.restoredFiles", resultObj.getSuccessFiles().size())).append("\n");
                for (String file : resultObj.getSuccessFiles()) {
                    failMsg.append("  - ").append(file).append("\n");
                }
            }
            showAlert(Alert.AlertType.WARNING, Messages.get("backup.ui.partialTitle"), failMsg.toString());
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
            List<EasyBackupTask> tasks = backupManager.queryTaskInfoByUser(currentUser);

            backupTaskList = FXCollections.observableArrayList(tasks);
            tableView.setItems(backupTaskList);
        } catch (Exception e) {
            log.error(Messages.log("backup.ui.log.loadFailed"), e.getMessage(), e);
            showAlert(Alert.AlertType.ERROR, Messages.get("common.error"), Messages.get("backup.ui.loadFailed", e.getMessage()));
        }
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
        
        Scene scene = new Scene(layout, 800, 500);
        com.easy.deploy.ui.component.common.UiStyles.apply(scene);
        detailStage.setScene(scene);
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
        Alert alert = new Alert(alertType);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }
}