package com.easy.deploy.ui.component.menu.host;

import com.easy.deploy.core.global.event.bean.EasyResult;
import com.easy.deploy.core.global.event.constant.EasyEventConstant;
import com.easy.deploy.core.global.event.manager.EasyNoticeEventManager;
import com.easy.deploy.core.global.event.notice.EasyNoticeEvent;
import com.easy.deploy.core.reader.beans.config.EasyHostHookConfig;
import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.easy.deploy.core.reader.beans.config.MultiEnvHostServerConfig;
import com.easy.deploy.core.reader.manager.MultiEnvManager;
import com.easy.deploy.core.reader.manager.db.HostDAO;
import com.easy.deploy.core.reader.manager.db.HostHookDAO;
import com.easy.deploy.core.reader.registry.ConfigRegistry;
import com.easy.deploy.core.reader.security.RSAUtils;
import org.springframework.beans.factory.annotation.Autowired;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.util.converter.IntegerStringConverter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public class EasyHostSettingMenu {
    private static final Logger log = LoggerFactory.getLogger(EasyHostSettingMenu.class);
    private final Stage ownerStage;

    private List<String> groupList = new ArrayList<>();

    // 数据模型
    private final ObservableList<String> leftItems = FXCollections.observableArrayList(groupList);

    ListView<String> groupListView;

    private Stage settingsStage;

    private ObservableList<HostServerConfig> obsHostList;

    // 表格选项模型
    private TableView<HostServerConfig> tableView = new TableView<>();

    private final ConfigRegistry configRegistry;
    private final MultiEnvManager multiEnvManager;

    public EasyHostSettingMenu(Stage ownerStage, ConfigRegistry configRegistry, MultiEnvManager multiEnvManager) {
        this.ownerStage = ownerStage;
        this.configRegistry = configRegistry;
        this.multiEnvManager = multiEnvManager;
    }

    public EasyHostSettingMenu(Stage ownerStage) {
        this.ownerStage = ownerStage;
        ConfigRegistry tempConfigRegistry = null;
        MultiEnvManager tempMultiEnvManager = null;
        try {
            tempConfigRegistry = com.easy.deploy.util.SpringContextUtil.getBean(ConfigRegistry.class);
            tempMultiEnvManager = com.easy.deploy.util.SpringContextUtil.getBean(MultiEnvManager.class);
        } catch (Exception e) {
            log.error("无法获取Spring Bean实例", e);
        }
        this.configRegistry = tempConfigRegistry;
        this.multiEnvManager = tempMultiEnvManager;
    }

    public void popupSettingMenu() {
        // 创建一个新的窗口（Stage）
        settingsStage = new Stage();

        // 设置窗口的标题
        settingsStage.setTitle("服务器管理");

        // 设置窗口为模态窗口（阻塞主窗口的交互）
        settingsStage.initModality(Modality.WINDOW_MODAL);
        settingsStage.initOwner(ownerStage); // 设置父窗口为主窗口

        // 左侧布局
        VBox leftBox = createGroupPane();

        // 右侧布局
        VBox rightBox = createHostListPane();

        refreshHost();

        // 底部按钮
        HBox bottomBox = createBottomPane(settingsStage);

        MultiEnvHostServerConfig currentEnv = multiEnvManager.getCurrentEnv();
        if (currentEnv != null) {
            groupListView.getSelectionModel().select(currentEnv.getEnv());
        }

        // 主布局
        BorderPane root = new BorderPane();
        root.setLeft(leftBox);
        root.setCenter(rightBox);
        root.setBottom(bottomBox);

        // 设置场景
        Scene scene = new Scene(root, 1000, 400);
        settingsStage.setScene(scene);
        settingsStage.show();

        // 创建场景并设置到窗口
        settingsStage.setScene(scene);

        // 显示设置窗口
        settingsStage.show();
    }

    private VBox createGroupPane() {
        Map<String, MultiEnvHostServerConfig> hostServerConfigMap = configRegistry.getHostServerConfigMap();
        Set<String> hostEnvSet = hostServerConfigMap.keySet();
        leftItems.setAll(hostEnvSet);
        // TreeView（或列表视图替代）
        groupListView = new ListView<>(leftItems);
        groupListView.getSelectionModel().setSelectionMode(SelectionMode.SINGLE);
        // 顶部新增和删除按钮
        Button groupAddButton = new Button("新建分组");
        groupAddButton.setStyle("-fx-border-color: transparent;-fx-font-size:12;");
        Button groupDeleteButton = new Button("删除分组");
        groupDeleteButton.setStyle("-fx-border-color: transparent;-fx-font-size:12;");

        // 新增分组按钮
        groupAddButton.setOnAction(e -> {
            popupAddHostGroupPan();
//            String newItem = "Item " + (leftItems.size() + 1);
//            leftItems.add(newItem);
        });
        // 删除分组按钮
        groupDeleteButton.setOnAction(e -> {
            String selectedItem = groupListView.getSelectionModel().getSelectedItem();
            if (selectedItem != null) {
                leftItems.remove(selectedItem);
                obsHostList.clear(); // 清空右侧数据
            }
        });

        // 监听左侧选择变化，联动更新右侧表格数据
        groupListView.getSelectionModel().selectedItemProperty().addListener((obs, oldVal, newVal) -> {
            if (newVal != null) {
                Map<String, MultiEnvHostServerConfig> newHostServerConfigMap = configRegistry.getHostServerConfigMap();
                MultiEnvHostServerConfig multiEnvHostServerConfig = newHostServerConfigMap.get(newVal);
                if (multiEnvHostServerConfig != null && multiEnvHostServerConfig.getHostServerConfigList() != null) {
                    obsHostList.setAll(multiEnvHostServerConfig.getHostServerConfigList());
                    multiEnvManager.switchTo(newVal);
                } else {
                    obsHostList.clear();
                }
                fireHostChangedListener();
            }
        });

        // 左侧布局
        HBox leftButtons = new HBox(10, groupAddButton, groupDeleteButton);
        VBox leftBox = new VBox(10, leftButtons, groupListView);
        leftBox.setPrefWidth(200);
        obsHostList = FXCollections.observableArrayList();
        return leftBox;
    }

    private VBox createHostListPane() {
        // 表格实现
        TableColumn<HostServerConfig, String> nameColumn = new TableColumn<>("服务器名称");
        nameColumn.setCellValueFactory(cellData -> new SimpleStringProperty(cellData.getValue().getDisplayName()));

        TableColumn<HostServerConfig, String> ipColumn = new TableColumn<>("ip");
        ipColumn.setCellValueFactory(cellData -> new SimpleStringProperty(cellData.getValue().getIp()));

        TableColumn<HostServerConfig, String> usernameColumn = new TableColumn<>("用户名");
        usernameColumn.setCellValueFactory(cellData -> new SimpleStringProperty(cellData.getValue().getUsername()));

        TableColumn<HostServerConfig, String> baseDirColumn = new TableColumn<>("项目根目录");
        baseDirColumn.setCellValueFactory(cellData -> new SimpleStringProperty(cellData.getValue().getBaseDir()));

        TableColumn<HostServerConfig, String> backupDirColumn = new TableColumn<>("备份根目录");
        backupDirColumn.setCellValueFactory(cellData -> new SimpleStringProperty(cellData.getValue().getBackupDir()));

        tableView.getColumns().setAll(nameColumn, ipColumn, usernameColumn, baseDirColumn, backupDirColumn);
        tableView.setItems(obsHostList);
        tableView.setOnMouseClicked(event -> {
            if (event.getClickCount() == 2) {
                popupHostPan(true);
            }
        });
        // 顶部新增和删除按钮
        Button addRightButton = new Button("新增");
        Button editHostButton = new Button("编辑");
        Button deleteRightButton = new Button("删除");

        // 右侧按钮功能
        addRightButton.setOnAction(e -> popupHostPan(false));
        deleteRightButton.setOnAction(e -> deleteHost());
        editHostButton.setOnAction(e -> popupHostPan(true));

        // 右侧布局
        HBox rightButtons = new HBox(10, addRightButton, editHostButton, deleteRightButton);
        VBox rightBox = new VBox(10, rightButtons, tableView);
        rightBox.setPrefWidth(200);
        return rightBox;
    }

    private HBox createBottomPane(Stage primaryStage) {
        Button exportButton = new Button("导出配置");
        exportButton.setStyle("-fx-background-color: #4CAF50; -fx-text-fill: white;");
        exportButton.setOnAction(e -> exportHosts());

        Button importButton = new Button("导入配置");
        importButton.setStyle("-fx-background-color: #2196F3; -fx-text-fill: white;");
        importButton.setOnAction(e -> importHosts());

        Button closeButton = new Button("关闭");
        closeButton.setOnAction(e -> primaryStage.close());

        HBox leftButtons = new HBox(10, exportButton, importButton);
        leftButtons.setAlignment(Pos.CENTER_LEFT);

        HBox rightButtons = new HBox(10, closeButton);
        rightButtons.setAlignment(Pos.CENTER_RIGHT);

        BorderPane bottomPane = new BorderPane();
        bottomPane.setLeft(leftButtons);
        bottomPane.setRight(rightButtons);
        bottomPane.setPadding(new Insets(10));

        HBox bottomBox = new HBox(bottomPane);
        bottomBox.setStyle("-fx-padding: 10;");
        HBox.setHgrow(bottomPane, javafx.scene.layout.Priority.ALWAYS);
        return bottomBox;
    }

    /**
     * 导出服务器配置到JSON文件
     */
    private void exportHosts() {
        Map<String, MultiEnvHostServerConfig> hostServerConfigMap = configRegistry.getHostServerConfigMap();
        if (hostServerConfigMap.isEmpty()) {
            showAlert(Alert.AlertType.WARNING, "导出提示", "没有可导出的服务器配置！");
            return;
        }

        FileChooser fileChooser = new FileChooser();
        fileChooser.setTitle("导出服务器配置");
        fileChooser.setInitialFileName("servers_export.json");
        fileChooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("JSON文件", "*.json"));

        File file = fileChooser.showSaveDialog(settingsStage);
        if (file != null) {
            try {
                String json = buildExportJson(hostServerConfigMap);
                try (BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8))) {
                    writer.write(json);
                }
                showAlert(Alert.AlertType.INFORMATION, "导出成功", "服务器配置已成功导出到:\n" + file.getAbsolutePath());
            } catch (Exception e) {
                log.error("导出服务器配置失败", e);
                showAlert(Alert.AlertType.ERROR, "导出失败", "导出过程中发生错误:\n" + e.getMessage());
            }
        }
    }

    /**
     * 构建导出的JSON字符串
     */
    private String buildExportJson(Map<String, MultiEnvHostServerConfig> configMap) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\n  \"environments\": [\n");

        List<String> envs = new ArrayList<>(configMap.keySet());
        for (int i = 0; i < envs.size(); i++) {
            String env = envs.get(i);
            MultiEnvHostServerConfig multiConfig = configMap.get(env);
            sb.append("    {\n");
            sb.append("      \"env\": \"").append(escapeJson(env)).append("\",\n");
            sb.append("      \"hosts\": [\n");

            List<HostServerConfig> hosts = multiConfig.getHostServerConfigList();
            if (hosts != null) {
                for (int j = 0; j < hosts.size(); j++) {
                    HostServerConfig host = hosts.get(j);
                    sb.append("        {\n");
                    sb.append("          \"displayName\": \"").append(escapeJson(host.getDisplayName())).append("\",\n");
                    sb.append("          \"ip\": \"").append(escapeJson(host.getIp())).append("\",\n");
                    sb.append("          \"port\": \"").append(escapeJson(host.getPort())).append("\",\n");
                    sb.append("          \"username\": \"").append(escapeJson(host.getUsername())).append("\",\n");
                    sb.append("          \"password\": \"").append(escapeJson(host.getPassword())).append("\",\n");
                    sb.append("          \"baseDir\": \"").append(escapeJson(host.getBaseDir())).append("\",\n");
                    sb.append("          \"backupDir\": \"").append(escapeJson(host.getBackupDir())).append("\"\n");
                    sb.append("        }").append(j < hosts.size() - 1 ? ",\n" : "\n");
                }
            }
            sb.append("      ]\n");
            sb.append("    }").append(i < envs.size() - 1 ? ",\n" : "\n");
        }

        sb.append("  ]\n}");
        return sb.toString();
    }

    private String escapeJson(String value) {
        if (value == null) return "";
        return value.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
    }

    /**
     * 从JSON文件导入服务器配置
     */
    private void importHosts() {
        FileChooser fileChooser = new FileChooser();
        fileChooser.setTitle("导入服务器配置");
        fileChooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("JSON文件", "*.json"));

        File file = fileChooser.showOpenDialog(settingsStage);
        if (file != null) {
            try {
                String json = readFileContent(file);
                List<HostImportData> importDataList = parseImportJson(json);

                if (importDataList.isEmpty()) {
                    showAlert(Alert.AlertType.WARNING, "导入提示", "文件中没有有效的服务器配置！");
                    return;
                }

                // 显示导入预览对话框
                showImportPreviewDialog(importDataList);

            } catch (Exception e) {
                log.error("导入服务器配置失败", e);
                showAlert(Alert.AlertType.ERROR, "导入失败", "导入过程中发生错误:\n" + e.getMessage());
            }
        }
    }

    private String readFileContent(File file) throws IOException {
        StringBuilder content = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                content.append(line).append("\n");
            }
        }
        return content.toString();
    }

    /**
     * 解析导入的JSON
     */
    private List<HostImportData> parseImportJson(String json) {
        List<HostImportData> result = new ArrayList<>();

        // 简单的JSON解析
        int envStart = json.indexOf("\"environments\"");
        if (envStart == -1) return result;

        String envArrayStr = json.substring(envStart);
        int arrayStart = envArrayStr.indexOf("[");
        int arrayEnd = envArrayStr.lastIndexOf("]");
        if (arrayStart == -1 || arrayEnd == -1) return result;

        String envArray = envArrayStr.substring(arrayStart + 1, arrayEnd);

        // 按环境分割
        int depth = 0;
        int start = 0;
        List<String> envBlocks = new ArrayList<>();
        for (int i = 0; i < envArray.length(); i++) {
            char c = envArray.charAt(i);
            if (c == '{') depth++;
            else if (c == '}') {
                depth--;
                if (depth == 0) {
                    envBlocks.add(envArray.substring(start, i + 1).trim());
                    start = i + 1;
                }
            }
        }

        for (String envBlock : envBlocks) {
            String env = extractJsonValue(envBlock, "env");
            if (env == null || env.isEmpty()) continue;

            int hostsStart = envBlock.indexOf("\"hosts\"");
            if (hostsStart == -1) continue;

            String hostsSection = envBlock.substring(hostsStart);
            int hostArrayStart = hostsSection.indexOf("[");
            int hostArrayEnd = hostsSection.lastIndexOf("]");
            if (hostArrayStart == -1 || hostArrayEnd == -1) continue;

            String hostArray = hostsSection.substring(hostArrayStart + 1, hostArrayEnd);

            // 解析每个host
            depth = 0;
            start = 0;
            for (int i = 0; i < hostArray.length(); i++) {
                char c = hostArray.charAt(i);
                if (c == '{') depth++;
                else if (c == '}') {
                    depth--;
                    if (depth == 0) {
                        String hostBlock = hostArray.substring(start, i + 1).trim();
                        HostImportData data = new HostImportData();
                        data.env = env;
                        data.displayName = extractJsonValue(hostBlock, "displayName");
                        data.ip = extractJsonValue(hostBlock, "ip");
                        data.port = extractJsonValue(hostBlock, "port");
                        data.username = extractJsonValue(hostBlock, "username");
                        data.password = extractJsonValue(hostBlock, "password");
                        data.baseDir = extractJsonValue(hostBlock, "baseDir");
                        data.backupDir = extractJsonValue(hostBlock, "backupDir");

                        if (data.ip != null && !data.ip.isEmpty()) {
                            result.add(data);
                        }
                        start = i + 1;
                    }
                }
            }
        }

        return result;
    }

    private String extractJsonValue(String json, String key) {
        String searchKey = "\"" + key + "\"";
        int keyIndex = json.indexOf(searchKey);
        if (keyIndex == -1) return null;

        int colonIndex = json.indexOf(":", keyIndex);
        if (colonIndex == -1) return null;

        int valueStart = json.indexOf("\"", colonIndex);
        if (valueStart == -1) return null;

        int valueEnd = valueStart + 1;
        while (valueEnd < json.length()) {
            char c = json.charAt(valueEnd);
            if (c == '"' && json.charAt(valueEnd - 1) != '\\') {
                break;
            }
            valueEnd++;
        }

        String value = json.substring(valueStart + 1, valueEnd);
        return unescapeJson(value);
    }

    private String unescapeJson(String value) {
        return value.replace("\\n", "\n")
                .replace("\\r", "\r")
                .replace("\\t", "\t")
                .replace("\\\"", "\"")
                .replace("\\\\", "\\");
    }

    /**
     * 显示导入预览对话框
     */
    private void showImportPreviewDialog(List<HostImportData> importDataList) {
        Stage previewStage = new Stage();
        previewStage.setTitle("导入预览");
        previewStage.initModality(Modality.WINDOW_MODAL);
        previewStage.initOwner(settingsStage);

        VBox content = new VBox(10);
        content.setPadding(new Insets(15));

        Label infoLabel = new Label("即将导入以下 " + importDataList.size() + " 个服务器配置:");
        infoLabel.setStyle("-fx-font-weight: bold;");

        // 创建预览表格
        TableView<HostImportData> previewTable = new TableView<>();
        previewTable.setPrefHeight(250);

        TableColumn<HostImportData, String> envCol = new TableColumn<>("环境");
        envCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().env));
        envCol.setPrefWidth(80);

        TableColumn<HostImportData, String> nameCol = new TableColumn<>("名称");
        nameCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().displayName));
        nameCol.setPrefWidth(120);

        TableColumn<HostImportData, String> ipCol = new TableColumn<>("IP");
        ipCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().ip));
        ipCol.setPrefWidth(120);

        TableColumn<HostImportData, String> userCol = new TableColumn<>("用户名");
        userCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().username));
        userCol.setPrefWidth(100);

        previewTable.getColumns().addAll(envCol, nameCol, ipCol, userCol);
        previewTable.setItems(FXCollections.observableArrayList(importDataList));

        // 导入选项
        CheckBox skipExisting = new CheckBox("跳过已存在的服务器 (根据IP+端口+用户名判断)");
        skipExisting.setSelected(true);

        HBox buttonBox = new HBox(10);
        buttonBox.setAlignment(Pos.CENTER_RIGHT);

        Button confirmButton = new Button("确认导入");
        confirmButton.setStyle("-fx-background-color: #4CAF50; -fx-text-fill: white;");
        confirmButton.setOnAction(e -> {
            executeImport(importDataList, skipExisting.isSelected());
            previewStage.close();
        });

        Button cancelButton = new Button("取消");
        cancelButton.setOnAction(e -> previewStage.close());

        buttonBox.getChildren().addAll(confirmButton, cancelButton);

        content.getChildren().addAll(infoLabel, previewTable, skipExisting, buttonBox);

        Scene scene = new Scene(content, 500, 400);
        previewStage.setScene(scene);
        previewStage.show();
    }

    /**
     * 执行导入操作
     */
    private void executeImport(List<HostImportData> importDataList, boolean skipExisting) {
        int imported = 0;
        int skipped = 0;

        Map<String, MultiEnvHostServerConfig> existingConfig = configRegistry.getHostServerConfigMap();

        for (HostImportData data : importDataList) {
            // 检查是否已存在
            boolean exists = false;
            if (skipExisting) {
                MultiEnvHostServerConfig envConfig = existingConfig.get(data.env);
                if (envConfig != null && envConfig.getHostServerConfigList() != null) {
                    for (HostServerConfig host : envConfig.getHostServerConfigList()) {
                        if (host.getIp().equals(data.ip) &&
                                host.getPort().equals(data.port) &&
                                host.getUsername().equals(data.username)) {
                            exists = true;
                            break;
                        }
                    }
                }
            }

            if (exists) {
                skipped++;
                continue;
            }

            // 确保环境存在
            if (!leftItems.contains(data.env)) {
                leftItems.add(data.env);
            }

            // 添加服务器
            try {
                int port = Integer.parseInt(data.port != null ? data.port : "22");
                multiEnvManager.addHost(
                        data.env,
                        data.displayName,
                        data.ip,
                        port,
                        data.username,
                        data.password,
                        data.baseDir,
                        data.backupDir
                );
                imported++;
            } catch (Exception e) {
                e.printStackTrace();
            }
        }

        refreshHost();
        fireHostChangedListener();

        String message = "导入完成!\n成功导入: " + imported + " 个\n跳过: " + skipped + " 个";
        showAlert(Alert.AlertType.INFORMATION, "导入结果", message);
    }

    private void showAlert(Alert.AlertType type, String title, String message) {
        showAlert(null, type, title, message);
    }

    /**
     * 弹出提示；指定 owner 时提示框显示在该窗口之上（macOS 上模态子窗口会遮住无 owner 的提示框）
     */
    private void showAlert(Stage owner, Alert.AlertType type, String title, String message) {
        Alert alert = new Alert(type);
        if (owner != null) {
            alert.initOwner(owner);
        }
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }

    private static String trim(String value) {
        return value == null ? "" : value.trim();
    }

    /**
     * 校验服务器表单，返回第一条错误信息，全部通过返回 null
     */
    static String validateHost(String env, String ip, String port, String username, String password,
                               String baseDir, String backupDir) {
        if (env == null || env.isBlank()) {
            return "请先在左侧选择一个分组";
        }
        if (ip.isEmpty()) {
            return "请填写服务器IP";
        }
        int portNumber;
        try {
            portNumber = Integer.parseInt(port);
        } catch (NumberFormatException e) {
            return "请填写正确的服务器端口";
        }
        if (portNumber < 1 || portNumber > 65535) {
            return "服务器端口必须在 1-65535 之间";
        }
        if (username.isEmpty()) {
            return "请填写用户名";
        }
        if (password == null || password.isEmpty()) {
            return "请填写密码";
        }
        if (!baseDir.startsWith("/")) {
            return "部署根目录必须是以 / 开头的绝对路径";
        }
        if (!backupDir.startsWith("/")) {
            return "备份根目录必须是以 / 开头的绝对路径";
        }
        if (baseDir.contains("${") || backupDir.contains("${")) {
            return "请把目录中的 ${hostUser} 替换为实际路径";
        }
        return null;
    }

    private static String rootMessage(Throwable e) {
        Throwable root = e;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        String message = root.getMessage();
        return message == null ? root.getClass().getSimpleName() : message;
    }

    /**
     * 导入数据临时类
     */
    private static class HostImportData {
        String env;
        String displayName;
        String ip;
        String port;
        String username;
        String password;
        String baseDir;
        String backupDir;
    }

    public void popupAddHostGroupPan() {
        // 创建一个新的窗口（Stage）
        Stage addHostEnvStage = new Stage();

        // 设置窗口的标题
        addHostEnvStage.setTitle("新增环境");

        // 设置窗口为模态窗口（阻塞主窗口的交互）
        addHostEnvStage.initModality(Modality.WINDOW_MODAL);
        addHostEnvStage.initOwner(settingsStage); // 设置父窗口为主窗口

        // 左侧布局
        TextField textField = new TextField();
        // 监听 Enter 键操作
        textField.setOnAction(event -> {
            String newEvnName = textField.getText();
            boolean notExists = true;
            for (String envName : this.leftItems) {
                if (envName.equals(newEvnName)) {
                    // 创建一个信息提示弹框
                    Alert alert = new Alert(Alert.AlertType.ERROR);
                    alert.setTitle("提示");
                    alert.setHeaderText("操作失败，该分支名称已存在");
//                    alert.setContentText("分支已存在");
                    // 显示弹框
                    alert.showAndWait();
                    notExists = false;
                    break;
                }
            }
            if (notExists) {
                this.leftItems.add(newEvnName);
                groupListView.getSelectionModel().select(newEvnName);
                textField.clear(); // 可选：清空文本框
                addHostEnvStage.close();
            }
        });

        // 主布局
        BorderPane root = new BorderPane();
        root.setCenter(textField);

        // 设置场景
        Scene scene = new Scene(root, 400, 50);
        addHostEnvStage.setScene(scene);
        addHostEnvStage.show();

        // 创建场景并设置到窗口
        addHostEnvStage.setScene(scene);

        // 显示设置窗口
        addHostEnvStage.show();
    }

    public void popupHostPan(boolean isEdit) {
        HostServerConfig selectedHost = tableView.getSelectionModel().getSelectedItem();
        String title = groupListView.getSelectionModel().getSelectedItem();
        // 服务器必须属于一个分组（easy_host.env 不能为空）
        if (!isEdit && (title == null || title.isBlank())) {
            showAlert(this.settingsStage, Alert.AlertType.WARNING, "提示",
                    leftItems.isEmpty() ? "还没有分组，请先点击左侧“新建分组”，输入名称后按回车"
                            : "请先在左侧选择一个分组");
            return;
        }
        if (isEdit && selectedHost == null) {
            showAlert(this.settingsStage, Alert.AlertType.WARNING, "提示", "请先在列表中选择要编辑的服务器");
            return;
        }
        // 创建一个新的窗口（Stage）
        Stage settingsStage = new Stage();

        // 设置窗口的标题
        settingsStage.setTitle(title);

        // 设置窗口为模态窗口（阻塞主窗口的交互）
        settingsStage.initModality(Modality.WINDOW_MODAL);
        settingsStage.initOwner(ownerStage); // 设置父窗口为主窗口

        // 设置界面的内容
        VBox layout = new VBox(10);
        layout.setStyle("-fx-padding: 20; -fx-alignment: center;");

        // 创建网格布局
        GridPane gridPane = new GridPane();
        gridPane.setPadding(new Insets(20));
        gridPane.setHgap(10);
        gridPane.setVgap(10);

        int row = 0;

        // 添加控件
        Label repoNameLabel = new Label("服务器名称:");
        TextField hostNameTextField = new TextField();
        gridPane.add(repoNameLabel, 0, row);
        gridPane.add(hostNameTextField, 1, row);
        if (isEdit) {
            hostNameTextField.setText(selectedHost.getDisplayName());
        }
        row ++;

        Label ipLabel = new Label("服务器IP:");
        TextField hostIPTextField = new TextField();
        gridPane.add(ipLabel, 0, row);
        gridPane.add(hostIPTextField, 1, row);
        if (isEdit) {
            hostIPTextField.setText(selectedHost.getIp());
        }
        row ++;

        Label portLabel = new Label("服务器端口:");
        TextField portTextField = new TextField();

        portTextField.setTextFormatter(new TextFormatter<>(new IntegerStringConverter(), 22, change -> {
            // 如果输入为空，允许（用于删除）
            if (change.getControlNewText().isEmpty()) {
                return change;
            }

            // 尝试解析为整数
            try {
                Integer.parseInt(change.getControlNewText());
                return change;  // 合法输入，允许
            } catch (NumberFormatException e) {
                return null;    // 非法输入，拒绝
            }
        }));
        gridPane.add(portLabel, 0, row);
        gridPane.add(portTextField, 1, row);
        if (isEdit) {
            portTextField.setText(selectedHost.getPort());
        }
        row ++;

        Label usernameLabel = new Label("用户名:");
        TextField usernameField = new TextField();
        gridPane.add(usernameLabel, 0, row);
        gridPane.add(usernameField, 1, row);
        if (isEdit) {
            usernameField.setText(selectedHost.getUsername());
        }
        row ++;

        Label passwordLabel = new Label("密码:");
        PasswordField passwordField = new PasswordField();
        passwordField.setMinWidth(300);
        Label passwordHint = new Label();
        passwordHint.setStyle("-fx-text-fill: #bd0c0c;");
        gridPane.add(passwordLabel, 0, row);
        gridPane.add(passwordField, 1, row);
        if (isEdit) {
            String password = null;
            try {
                password = RSAUtils.decrypt(selectedHost.getPassword());
            } catch (Exception e) {
                log.error("解密密码失败", e);
            }
            if (password != null) {
                passwordField.setText(password);
            } else {
                passwordHint.setText("已保存密码可能被篡改，请重新填写！");
            }
        }
        passwordField.textProperty().addListener((obs, oldValue, newValue) -> {
            passwordHint.setText("");
        });
        row ++;

        Label baseDirLabel = new Label("部署根目录:");
        TextField baseDirField = new TextField();
        gridPane.add(baseDirLabel, 0, row);
        gridPane.add(baseDirField, 1, row);
        if (isEdit) {
            baseDirField.setText(selectedHost.getBaseDir());
        } else {
            baseDirField.setText("/export/home/${hostUser}");
        }
        row ++;

        Label backupDirLabel = new Label("备份根目录:");
        TextField backupDirField = new TextField();
        gridPane.add(backupDirLabel, 0, row);
        gridPane.add(backupDirField, 1, row);
        if (isEdit) {
            backupDirField.setText(selectedHost.getBackupDir());
        } else {
            backupDirField.setText("/export/home/${hostUser}/backup");
        }
        row ++;

        // 编辑模式加载已保存的钩子配置
        EasyHostHookConfig savedHookConfig = null;
        if (isEdit) {
            savedHookConfig = loadHookConfig(selectedHost.getId());
        }

        // 增量同步开关（默认开启）：只上传有变化的文件
        Label incrementalSyncLabel = new Label("增量同步:");
        CheckBox incrementalSyncCheckBox = new CheckBox("只上传有变化的文件");
        incrementalSyncCheckBox.setSelected(savedHookConfig == null || savedHookConfig.isIncrementalSyncEnabled());
        gridPane.add(incrementalSyncLabel, 0, row);
        gridPane.add(incrementalSyncCheckBox, 1, row);
        row ++;

        // 前置钩子：本地执行，备份前执行，失败中止部署
        Label preHookLabel = new Label("前置钩子(本地):");
        TextField preHookField = new TextField();
        preHookField.setPromptText("如：mvn package -DskipTests");
        gridPane.add(preHookLabel, 0, row);
        gridPane.add(preHookField, 1, row);
        if (savedHookConfig != null && savedHookConfig.getPreHook() != null) {
            preHookField.setText(savedHookConfig.getPreHook());
        }
        row ++;

        // 后置钩子：远程SSH执行，全部文件上传完成后执行
        Label postHookLabel = new Label("后置钩子(远程):");
        TextField postHookField = new TextField();
        postHookField.setPromptText("如：systemctl restart xxx");
        gridPane.add(postHookLabel, 0, row);
        gridPane.add(postHookField, 1, row);
        if (savedHookConfig != null && savedHookConfig.getPostHook() != null) {
            postHookField.setText(savedHookConfig.getPostHook());
        }
        row ++;

        // 钩子超时时间（秒）
        Label hookTimeoutLabel = new Label("钩子超时(秒):");
        TextField hookTimeoutField = new TextField();
        hookTimeoutField.setText(String.valueOf(savedHookConfig != null
                ? savedHookConfig.getHookTimeoutSeconds() : EasyHostHookConfig.DEFAULT_TIMEOUT_SECONDS));
        hookTimeoutField.setTextFormatter(new TextFormatter<>(new IntegerStringConverter(),
                savedHookConfig != null ? savedHookConfig.getHookTimeoutSeconds() : EasyHostHookConfig.DEFAULT_TIMEOUT_SECONDS,
                change -> {
                    if (change.getControlNewText().isEmpty()) {
                        return change;
                    }
                    try {
                        Integer.parseInt(change.getControlNewText());
                        return change;
                    } catch (NumberFormatException e) {
                        return null;
                    }
                }));
        gridPane.add(hookTimeoutLabel, 0, row);
        gridPane.add(hookTimeoutField, 1, row);
        row ++;

        Button saveButton = new Button("保存设置");
        gridPane.add(saveButton, 1, row, 3, 1);


        saveButton.setOnAction(event -> {
            // 分组以打开窗口时选中的为准（窗口标题），编辑时以主机自身的分组为准
            String env = isEdit && selectedHost != null ? selectedHost.getEnv() : title;
            // 获取数据
            String hostname = trim(hostNameTextField.getText());
            String hostIP = trim(hostIPTextField.getText());
            String port = trim(portTextField.getText());
            String username = trim(usernameField.getText());
            String password = passwordField.getText();
            String baseDir = trim(baseDirField.getText());
            String backupDir = trim(backupDirField.getText());

            String error = validateHost(env, hostIP, port, username, password, baseDir, backupDir);
            if (error != null) {
                showAlert(settingsStage, Alert.AlertType.WARNING, "保存提示", error);
                return;
            }

            int hostId;
            try {
                password = RSAUtils.encrypt(password);
                if (isEdit) {
                    multiEnvManager.updateHost(selectedHost.getId(), env, hostname, hostIP, Integer.parseInt(port), username, password, baseDir, backupDir);
                    hostId = selectedHost.getId();
                } else {
                    multiEnvManager.addHost(env, hostname, hostIP, Integer.parseInt(port), username, password, baseDir, backupDir);
                    // 新增后回查主机ID，用于保存钩子配置
                    hostId = findHostId(env, hostIP, username);
                }
            } catch (Exception e) {
                log.error("保存服务器失败: env={}, ip={}", env, hostIP, e);
                showAlert(settingsStage, Alert.AlertType.ERROR, "保存失败", "保存服务器失败：\n" + rootMessage(e));
                return;
            }
            // 保存钩子配置（前置/后置钩子、超时时间、增量同步开关）
            saveHookConfig(hostId, preHookField.getText(), postHookField.getText(),
                    hookTimeoutField.getText(), incrementalSyncCheckBox.isSelected());
            refreshHost();
            fireHostChangedListener();

            settingsStage.close();
            showAlert(this.settingsStage, Alert.AlertType.INFORMATION, "保存成功", isEdit ? "修改成功！" : "新增成功！");
        });

        // 创建场景和设置
        Scene scene = new Scene(gridPane, 600, 480);

        Button closeButton = new Button("Close");
        closeButton.setOnAction(event -> settingsStage.close()); // 关闭设置窗口
        layout.getChildren().addAll( closeButton);

        // 创建场景并设置到窗口
        settingsStage.setScene(scene);

        // 显示设置窗口
        settingsStage.show();
    }

    private void deleteHost() {
        ObservableList<HostServerConfig> selectedHosts = tableView.getSelectionModel().getSelectedItems();
        for (HostServerConfig host : selectedHosts) {
            multiEnvManager.deleteHost(host.getEnv(), host.getIp(), host.getUsername());
            // 同步删除该主机的钩子配置
            deleteHookConfig(host.getId());
        }
        refreshHost();
        fireHostChangedListener();
    }

    /**
     * 加载主机的钩子配置，未配置或查询失败返回null
     */
    private EasyHostHookConfig loadHookConfig(int hostId) {
        HostHookDAO hostHookDAO = getHostHookDAO();
        if (hostHookDAO == null || hostId <= 0) {
            return null;
        }
        try {
            return hostHookDAO.findByHostId(hostId);
        } catch (Exception e) {
            log.warn("查询主机钩子配置失败: hostId={}", hostId, e);
            return null;
        }
    }

    /**
     * 保存主机的钩子配置到 easy_host_hook 表
     */
    private void saveHookConfig(int hostId, String preHook, String postHook, String hookTimeout, boolean incrementalSyncEnabled) {
        HostHookDAO hostHookDAO = getHostHookDAO();
        if (hostHookDAO == null || hostId <= 0) {
            log.warn("无法保存钩子配置: hostId={}", hostId);
            return;
        }
        try {
            EasyHostHookConfig hookConfig = new EasyHostHookConfig(hostId);
            hookConfig.setPreHook(preHook != null && !preHook.trim().isEmpty() ? preHook.trim() : null);
            hookConfig.setPostHook(postHook != null && !postHook.trim().isEmpty() ? postHook.trim() : null);
            int timeout = EasyHostHookConfig.DEFAULT_TIMEOUT_SECONDS;
            if (hookTimeout != null && !hookTimeout.trim().isEmpty()) {
                timeout = Integer.parseInt(hookTimeout.trim());
            }
            hookConfig.setHookTimeoutSeconds(timeout);
            hookConfig.setIncrementalSyncEnabled(incrementalSyncEnabled);
            hostHookDAO.saveOrUpdate(hookConfig);
        } catch (Exception e) {
            log.error("保存钩子配置失败: hostId={}", hostId, e);
            showAlert(Alert.AlertType.ERROR, "保存提示", "钩子配置保存失败:\n" + e.getMessage());
        }
    }

    /**
     * 删除主机的钩子配置
     */
    private void deleteHookConfig(int hostId) {
        HostHookDAO hostHookDAO = getHostHookDAO();
        if (hostHookDAO == null || hostId <= 0) {
            return;
        }
        try {
            hostHookDAO.deleteByHostId(hostId);
        } catch (Exception e) {
            log.warn("删除钩子配置失败: hostId={}", hostId, e);
        }
    }

    /**
     * 新增主机后回查主机ID
     */
    private int findHostId(String env, String ip, String username) {
        try {
            HostDAO hostDAO = com.easy.deploy.util.SpringContextUtil.getBean(HostDAO.class);
            Integer id = hostDAO.findIdByEnvIpUsername(env, ip, username);
            return id != null ? id : -1;
        } catch (Exception e) {
            log.error("回查主机ID失败: env={}, ip={}", env, ip, e);
            return -1;
        }
    }

    /**
     * 获取HostHookDAO实例
     */
    private HostHookDAO getHostHookDAO() {
        try {
            return com.easy.deploy.util.SpringContextUtil.getBean(HostHookDAO.class);
        } catch (Exception e) {
            log.error("无法获取HostHookDAO实例", e);
            return null;
        }
    }


    private void fireHostChangedListener() {
        EasyNoticeEventManager.fireEasyResultEvent(new EasyNoticeEvent(new EasyResult(EasyEventConstant.EASY_RESULT_HOST_REFRESH)));
    }

    private void refreshHost() {
        configRegistry.refresh();
        multiEnvManager.refresh();
        String selectedGroup = this.groupListView.getSelectionModel().getSelectedItem();
        if (selectedGroup != null) {
            MultiEnvHostServerConfig multiEnvHostServerConfig = configRegistry.getHostServerConfigMap().get(selectedGroup);
            if (multiEnvHostServerConfig == null) {
                obsHostList.clear();
            } else {
                obsHostList.setAll(multiEnvHostServerConfig.getHostServerConfigList());
            }

        }
    }

}
