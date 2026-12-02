package com.easy.deploy.ui.component.menu.backup;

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
        backupStage.setTitle("备份管理");
        backupStage.initModality(Modality.WINDOW_MODAL);
        backupStage.initOwner(ownerStage);
        
        // 创建界面布局
        VBox layout = new VBox(10);
        layout.setPadding(new Insets(20));
        
        // 创建表格显示备份记录
        tableView = new TableView<>();
        tableView.setPrefHeight(400);
        
        // 创建列
        TableColumn<EasyBackupTask, String> taskIdCol = new TableColumn<>("任务ID");
        taskIdCol.setCellValueFactory(cellData -> 
            new javafx.beans.property.SimpleStringProperty(cellData.getValue().getTaskId()));
        
        TableColumn<EasyBackupTask, String> backupTimeCol = new TableColumn<>("备份时间");
        backupTimeCol.setCellValueFactory(cellData -> {
            String backupTime = cellData.getValue().getBackupTime();
            return new javafx.beans.property.SimpleStringProperty(formatBackupTime(backupTime));
        });
        
        TableColumn<EasyBackupTask, String> hostInfoCol = new TableColumn<>("服务器信息");
        hostInfoCol.setCellValueFactory(cellData -> {
            if (cellData.getValue().getHostInfo() != null) {
                String displayName = cellData.getValue().getHostInfo().getDisplayName();
                String ip = cellData.getValue().getHostInfo().getIp();
                String port = cellData.getValue().getHostInfo().getPort();
                String info = displayName != null ? displayName : ip;
                info += " (" + ip + ":" + port + ")";
                return new javafx.beans.property.SimpleStringProperty(info);
            }
            return new javafx.beans.property.SimpleStringProperty("未知");
        });
        
        TableColumn<EasyBackupTask, String> fileCountCol = new TableColumn<>("文件数量");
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
        Button restoreButton = new Button("一键回退");
        Button refreshButton = new Button("刷新");
        Button closeButton = new Button("关闭");
        
        buttonBox.getChildren().addAll(restoreButton, refreshButton, closeButton);
        
        // 添加组件到布局
        layout.getChildren().addAll(new Label("备份列表:"), tableView, buttonBox);
        
        // 回退按钮事件
        restoreButton.setOnAction(event -> {
            EasyBackupTask selectedTask = tableView.getSelectionModel().getSelectedItem();
            if (selectedTask != null) {
                Alert confirmAlert = new Alert(Alert.AlertType.CONFIRMATION);
                confirmAlert.setTitle("确认回退");
                confirmAlert.setHeaderText(null);
                confirmAlert.setContentText("确定要回退到备份任务 " + selectedTask.getTaskId() +
                    " 吗？此操作将覆盖当前文件！");

                var result = confirmAlert.showAndWait();
                if (result.isPresent() && result.get() == ButtonType.OK) {
                    try {
                        log.info("开始执行备份回退操作，任务ID: {}", selectedTask.getTaskId());
                        EasyBackupManager.RestoreResult resultObj = backupManager.restore(selectedTask.getTaskId());

                        if (resultObj.isSuccess()) {
                            // 构建成功信息
                            StringBuilder successMsg = new StringBuilder("备份回退操作已完成！\n\n");
                            if (!resultObj.getSuccessFiles().isEmpty()) {
                                successMsg.append("成功恢复的文件 (").append(resultObj.getSuccessFiles().size()).append(" 个):\n");
                                for (String file : resultObj.getSuccessFiles()) {
                                    successMsg.append("  - ").append(file).append("\n");
                                }
                            }

                            showAlert(Alert.AlertType.INFORMATION, "成功", successMsg.toString());
                        } else {
                            // 构建失败信息
                            StringBuilder failMsg = new StringBuilder("备份回退操作部分失败：\n\n");
                            if (!resultObj.getFailedFiles().isEmpty()) {
                                failMsg.append("失败的文件 (").append(resultObj.getFailedFiles().size()).append(" 个):\n");
                                for (String file : resultObj.getFailedFiles()) {
                                    failMsg.append("  - ").append(file).append("\n");
                                }
                            }

                            if (!resultObj.getSuccessFiles().isEmpty()) {
                                failMsg.append("\n成功恢复的文件 (").append(resultObj.getSuccessFiles().size()).append(" 个):\n");
                                for (String file : resultObj.getSuccessFiles()) {
                                    failMsg.append("  - ").append(file).append("\n");
                                }
                            }

                            showAlert(Alert.AlertType.WARNING, "部分失败", failMsg.toString());
                        }
                    } catch (Exception e) {
                        log.error("备份回退失败: {}", e.getMessage(), e);
                        showAlert(Alert.AlertType.ERROR, "错误", "备份回退失败: " + e.getMessage());
                    }
                }
            } else {
                showAlert(Alert.AlertType.WARNING, "警告", "请选择要回退的备份记录！");
            }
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
        backupStage.setScene(scene);
        
        // 显示窗口
        backupStage.show();
    }
    
    /**
     * 加载备份数据
     */
    private void loadBackupData() {
        try {
            // 获取当前用户名
            String currentUser = System.getenv("USERNAME");
            if (currentUser == null || currentUser.isEmpty()) {
                currentUser = System.getProperty("user.name");
            }

            // 根据当前用户名查询备份任务
            List<EasyBackupTask> tasks = backupManager.queryTaskInfoByUser(currentUser);

            backupTaskList = FXCollections.observableArrayList(tasks);
            tableView.setItems(backupTaskList);
        } catch (Exception e) {
            log.error("加载备份数据失败: {}", e.getMessage(), e);
            showAlert(Alert.AlertType.ERROR, "错误", "加载备份数据失败: " + e.getMessage());
        }
    }
    
    /**
     * 显示备份详情
     */
    private void showBackupDetails(EasyBackupTask task, Stage parentStage) {
        Stage detailStage = new Stage();
        detailStage.setTitle("备份详情 - 任务ID: " + task.getTaskId());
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
        info.append("任务ID: ").append(task.getTaskId()).append("\n");
        info.append("备份时间: ").append(formatBackupTime(task.getBackupTime())).append("\n");
        if (task.getHostInfo() != null) {
            info.append("服务器: ").append(task.getHostInfo().getDisplayName()).append("\n");
            info.append("IP地址: ").append(task.getHostInfo().getIp()).append("\n");
            info.append("端口: ").append(task.getHostInfo().getPort()).append("\n");
        }
        info.append("文件数量: ").append(task.getBackupFileList() != null ?
            task.getBackupFileList().size() : 0).append("\n");
        
        infoArea.setText(info.toString());
        
        // 创建文件列表表格
        TableView<com.easy.deploy.core.deploy.bean.EasyBackupFile> fileTable = 
            new TableView<>();
        fileTable.setPrefHeight(300);
        
        TableColumn<com.easy.deploy.core.deploy.bean.EasyBackupFile, String> sourceCol = 
            new TableColumn<>("原文件路径");
        sourceCol.setCellValueFactory(cellData -> 
            new javafx.beans.property.SimpleStringProperty(cellData.getValue().getSourcePath()));
        
        TableColumn<com.easy.deploy.core.deploy.bean.EasyBackupFile, String> backupCol = 
            new TableColumn<>("备份文件路径");
        backupCol.setCellValueFactory(cellData -> 
            new javafx.beans.property.SimpleStringProperty(cellData.getValue().getBackupPath()));
        
        TableColumn<com.easy.deploy.core.deploy.bean.EasyBackupFile, String> timeCol =
            new TableColumn<>("备份时间");
        timeCol.setCellValueFactory(cellData ->
            new javafx.beans.property.SimpleStringProperty(formatBackupTime(cellData.getValue().getBackupTime())));
        
        fileTable.getColumns().addAll(sourceCol, backupCol, timeCol);
        
        if (task.getBackupFileList() != null) {
            fileTable.setItems(FXCollections.observableArrayList(task.getBackupFileList()));
        }
        
        Button closeButton = new Button("关闭");
        closeButton.setOnAction(event -> detailStage.close());
        
        layout.getChildren().addAll(new Label("备份信息:"), infoArea, 
            new Label("备份文件列表:"), fileTable, closeButton);
        
        Scene scene = new Scene(layout, 800, 500);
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
            return dateTime.format(java.time.format.DateTimeFormatter.ofPattern("yyyy年MM月dd日 HH:mm:ss"));
        } catch (NumberFormatException e) {
            log.warn("无法解析时间戳: {}", timestamp, e);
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