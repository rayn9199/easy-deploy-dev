package com.easy.deploy.ui.component.menu.host;

import com.easy.deploy.ui.theme.EasyTheme;

import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.easy.deploy.core.reader.beans.config.MultiEnvHostServerConfig;
import com.easy.deploy.core.reader.manager.MultiEnvManager;
import com.easy.deploy.core.reader.registry.ConfigRegistry;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Modality;
import javafx.stage.Stage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 服务器配置的导出/导入
 */
class HostImportExport {
    private static final Logger log = LoggerFactory.getLogger(HostImportExport.class);

    private final Stage ownerStage;
    private final ConfigRegistry configRegistry;
    private final MultiEnvManager multiEnvManager;
    private final ObservableList<String> leftItems;
    private final Runnable refreshCallback;
    private final Runnable hostChangedCallback;

    HostImportExport(Stage ownerStage, ConfigRegistry configRegistry, MultiEnvManager multiEnvManager,
                     ObservableList<String> leftItems, Runnable refreshCallback, Runnable hostChangedCallback) {
        this.ownerStage = ownerStage;
        this.configRegistry = configRegistry;
        this.multiEnvManager = multiEnvManager;
        this.leftItems = leftItems;
        this.refreshCallback = refreshCallback;
        this.hostChangedCallback = hostChangedCallback;
    }

    /**
     * 导出服务器配置到JSON文件
     */
    void exportHosts() {
        Map<String, MultiEnvHostServerConfig> hostServerConfigMap = configRegistry.getHostServerConfigMap();
        if (hostServerConfigMap.isEmpty()) {
            EasyHostSettingMenu.showAlert(Alert.AlertType.WARNING, Messages.get("host.export.title"), Messages.get("host.export.empty"));
            return;
        }

        Alert credentialNotice = com.easy.deploy.ui.component.common.EasyAlert.create(Alert.AlertType.CONFIRMATION);
        credentialNotice.initOwner(ownerStage);
        credentialNotice.setTitle(Messages.get("host.export.dialogTitle"));
        credentialNotice.setHeaderText(null);
        credentialNotice.setContentText(Messages.get("host.export.credentialNotice"));
        if (credentialNotice.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) {
            return;
        }

        FileChooser fileChooser = new FileChooser();
        fileChooser.setTitle(Messages.get("host.export.dialogTitle"));
        fileChooser.setInitialFileName("servers_export.json");
        fileChooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(Messages.get("host.file.json"), "*.json"));

        File file = fileChooser.showSaveDialog(ownerStage);
        if (file != null) {
            try {
                String json = buildExportJson(hostServerConfigMap);
                try (BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8))) {
                    writer.write(json);
                }
                EasyHostSettingMenu.showAlert(Alert.AlertType.INFORMATION, Messages.get("host.export.successTitle"), Messages.get("host.export.success", file.getAbsolutePath()));
            } catch (Exception e) {
                log.error(Messages.log("host.log.exportFailed"), e);
                EasyHostSettingMenu.showAlert(Alert.AlertType.ERROR, Messages.get("host.export.failedTitle"), Messages.get("host.export.failed", e.getMessage()));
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
                    sb.append("          \"backupDir\": \"").append(escapeJson(host.getBackupDir())).append("\",\n");
                    sb.append("          \"authType\": \"").append(escapeJson(host.getAuthType())).append("\",\n");
                    sb.append("          \"privateKeyPath\": \"").append(escapeJson(host.getPrivateKeyPath())).append("\",\n");
                    sb.append("          \"passphrase\": \"").append(escapeJson(host.getPassphrase())).append("\",\n");
                    sb.append("          \"channelType\": \"").append(escapeJson(host.getChannelType())).append("\",\n");
                    sb.append("          \"jumpHost\": \"").append(escapeJson(host.getJumpHost())).append("\",\n");
                    sb.append("          \"jumpPort\": \"").append(escapeJson(host.getJumpPort())).append("\",\n");
                    sb.append("          \"jumpUsername\": \"").append(escapeJson(host.getJumpUsername())).append("\",\n");
                    sb.append("          \"jumpAuthType\": \"").append(escapeJson(host.getJumpAuthType())).append("\",\n");
                    sb.append("          \"jumpPassword\": \"").append(escapeJson(host.getJumpPassword())).append("\",\n");
                    sb.append("          \"jumpPrivateKeyPath\": \"").append(escapeJson(host.getJumpPrivateKeyPath())).append("\",\n");
                    sb.append("          \"jumpPassphrase\": \"").append(escapeJson(host.getJumpPassphrase())).append("\",\n");
                    sb.append("          \"agentRelayUrl\": \"").append(escapeJson(host.getAgentRelayUrl())).append("\",\n");
                    sb.append("          \"agentId\": \"").append(escapeJson(host.getAgentId())).append("\",\n");
                    sb.append("          \"agentToken\": \"").append(escapeJson(host.getAgentToken())).append("\"\n");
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
    void importHosts() {
        FileChooser fileChooser = new FileChooser();
        fileChooser.setTitle(Messages.get("host.import.dialogTitle"));
        fileChooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(Messages.get("host.file.json"), "*.json"));

        File file = fileChooser.showOpenDialog(ownerStage);
        if (file != null) {
            try {
                String json = readFileContent(file);
                List<HostImportData> importDataList = parseImportJson(json);

                if (importDataList.isEmpty()) {
                    EasyHostSettingMenu.showAlert(Alert.AlertType.WARNING, Messages.get("host.import.title"), Messages.get("host.import.empty"));
                    return;
                }

                for (HostImportData data : importDataList) {
                    String error = validateImport(data);
                    if (error != null) {
                        data.validationError = error;
                    }
                }
                showImportPreviewDialog(importDataList);

            } catch (Exception e) {
                log.error(Messages.log("host.log.importFailed"), e);
                EasyHostSettingMenu.showAlert(Alert.AlertType.ERROR, Messages.get("host.import.failedTitle"), Messages.get("host.import.failed", e.getMessage()));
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
                        data.authType = extractJsonValue(hostBlock, "authType");
                        data.privateKeyPath = extractJsonValue(hostBlock, "privateKeyPath");
                        data.passphrase = extractJsonValue(hostBlock, "passphrase");
                        data.channelType = extractJsonValue(hostBlock, "channelType");
                        data.jumpHost = extractJsonValue(hostBlock, "jumpHost");
                        data.jumpPort = extractJsonValue(hostBlock, "jumpPort");
                        data.jumpUsername = extractJsonValue(hostBlock, "jumpUsername");
                        data.jumpAuthType = extractJsonValue(hostBlock, "jumpAuthType");
                        data.jumpPassword = extractJsonValue(hostBlock, "jumpPassword");
                        data.jumpPrivateKeyPath = extractJsonValue(hostBlock, "jumpPrivateKeyPath");
                        data.jumpPassphrase = extractJsonValue(hostBlock, "jumpPassphrase");
                        data.agentRelayUrl = extractJsonValue(hostBlock, "agentRelayUrl");
                        data.agentId = extractJsonValue(hostBlock, "agentId");
                        data.agentToken = extractJsonValue(hostBlock, "agentToken");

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
        previewStage.setTitle(Messages.get("host.import.previewTitle"));
        previewStage.initModality(Modality.WINDOW_MODAL);
        previewStage.initOwner(ownerStage);

        VBox content = new VBox(10);
        content.setPadding(new Insets(15));

        Label infoLabel = new Label(Messages.get("host.import.previewInfo", importDataList.size()));
        infoLabel.setStyle("-fx-font-weight: bold;");

        // 创建预览表格
        TableView<HostImportData> previewTable = new TableView<>();
        previewTable.setPrefHeight(250);

        TableColumn<HostImportData, String> envCol = new TableColumn<>(Messages.get("host.import.column.env"));
        envCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().env));
        envCol.setPrefWidth(80);

        TableColumn<HostImportData, String> nameCol = new TableColumn<>(Messages.get("host.import.column.name"));
        nameCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().displayName));
        nameCol.setPrefWidth(120);

        TableColumn<HostImportData, String> ipCol = new TableColumn<>("IP");
        ipCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().ip));
        ipCol.setPrefWidth(120);

        TableColumn<HostImportData, String> userCol = new TableColumn<>(Messages.get("host.column.username"));
        userCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().username));
        userCol.setPrefWidth(100);

        TableColumn<HostImportData, String> statusCol = new TableColumn<>(Messages.get("host.import.column.status"));
        statusCol.setPrefWidth(210);

        previewTable.getColumns().addAll(envCol, nameCol, ipCol, userCol, statusCol);
        previewTable.setItems(FXCollections.observableArrayList(importDataList));

        CheckBox skipExisting = new CheckBox(Messages.get("host.import.skipExisting"));
        skipExisting.setSelected(true);
        statusCol.setCellValueFactory(c -> new SimpleStringProperty(importStatus(c.getValue(), skipExisting.isSelected())));
        skipExisting.setOnAction(event -> previewTable.refresh());

        HBox buttonBox = new HBox(10);
        buttonBox.setAlignment(Pos.CENTER_RIGHT);

        Button confirmButton = new Button(Messages.get("host.import.confirm"));
        confirmButton.getStyleClass().add(com.easy.deploy.ui.theme.EasyTheme.BTN_PRIMARY);
        confirmButton.setDisable(importDataList.stream().allMatch(data -> data.validationError != null));
        confirmButton.setOnAction(e -> {
            previewStage.close();
            executeImportWithProgress(importDataList, skipExisting.isSelected());
        });

        Button cancelButton = new Button(Messages.get("common.cancel"));
        cancelButton.setOnAction(e -> previewStage.close());

        buttonBox.getChildren().addAll(confirmButton, cancelButton);

        content.getChildren().addAll(infoLabel, previewTable, skipExisting, buttonBox);

        com.easy.deploy.ui.component.common.WindowChrome.installWithHeader(previewStage, content, 850, 440);
        previewStage.show();
    }

    /**
     * 后台执行导入：逐条进度和当前对象可见，写入中的操作真实呈现
     */
    private void executeImportWithProgress(List<HostImportData> importDataList, boolean skipExisting) {
        Stage progressStage = new Stage();
        progressStage.setTitle(Messages.get("host.import.progressTitle"));
        progressStage.initModality(Modality.WINDOW_MODAL);
        progressStage.initOwner(ownerStage);
        Label progressLabel = new Label(Messages.get("host.import.progressStart"));
        progressLabel.setWrapText(true);
        ProgressIndicator indicator = new ProgressIndicator();
        VBox progressLayout = new VBox(12, indicator, progressLabel);
        progressLayout.setPadding(new Insets(18));
        progressLayout.setAlignment(Pos.CENTER);
        com.easy.deploy.ui.component.common.WindowChrome.installWithHeader(progressStage, progressLayout, 420, 140);
        progressStage.show();

        Thread thread = new Thread(() -> {
            ImportResult result = executeImport(importDataList, skipExisting,
                    current -> javafx.application.Platform.runLater(() -> progressLabel.setText(
                            Messages.get("host.import.progressCurrent", current.env + "/" + current.ip))));
            javafx.application.Platform.runLater(() -> {
                progressStage.close();
                showImportResult(result);
            });
        });
        thread.setDaemon(true);
        thread.start();
    }

    /**
     * 执行导入操作
     */
    private ImportResult executeImport(List<HostImportData> importDataList, boolean skipExisting,
                                       java.util.function.Consumer<HostImportData> progress) {
        ImportResult result = new ImportResult();
        for (HostImportData data : importDataList) {
            if (progress != null) {
                progress.accept(data);
            }
            if (data.validationError != null) {
                result.failed++;
                result.errors.add(data.env + '/' + data.ip + ": " + data.validationError);
                continue;
            }
            if (skipExisting && isExisting(data)) {
                result.skipped++;
                continue;
            }
            try {
                multiEnvManager.addHost(toHostConfig(data));
                result.imported++;
            } catch (Exception e) {
                result.failed++;
                result.errors.add(data.env + '/' + data.ip + ": " + HostConnectionTester.rootMessage(e));
                log.error(Messages.log("host.log.importFailed"), e);
            }
        }
        javafx.application.Platform.runLater(() -> {
            refreshCallback.run();
            hostChangedCallback.run();
        });
        return result;
    }

    private void showImportResult(ImportResult result) {
        StringBuilder message = new StringBuilder(Messages.get("host.import.resultDetailed",
                result.imported, result.skipped, result.failed));
        if (!result.errors.isEmpty()) {
            message.append("\n\n").append(String.join("\n", result.errors));
        }
        EasyHostSettingMenu.showAlert(result.failed == 0 ? Alert.AlertType.INFORMATION : Alert.AlertType.WARNING,
                Messages.get("host.import.resultTitle"), message.toString());
    }

    private String importStatus(HostImportData data, boolean skipExisting) {
        if (data.validationError != null) {
            return Messages.get("host.import.invalid", data.validationError);
        }
        if (skipExisting && isExisting(data)) {
            return Messages.get("host.import.existing");
        }
        return Messages.get("host.import.newServer");
    }

    private boolean isExisting(HostImportData data) {
        MultiEnvHostServerConfig envConfig = configRegistry.getHostServerConfigMap().get(data.env);
        if (envConfig == null || envConfig.getHostServerConfigList() == null) {
            return false;
        }
        String port = data.port == null || data.port.isEmpty() ? "22" : data.port;
        return envConfig.getHostServerConfigList().stream().anyMatch(host -> host.getIp().equals(data.ip)
                && host.getPort().equals(port) && host.getUsername().equals(data.username));
    }

    private HostServerConfig toHostConfig(HostImportData data) {
        HostServerConfig config = new HostServerConfig();
        config.setEnv(data.env);
        config.setDisplayName(data.displayName);
        config.setIp(data.ip);
        config.setPort(data.port != null && !data.port.isEmpty() ? data.port : "22");
        config.setUsername(data.username);
        config.setPassword(data.password);
        config.setBaseDir(data.baseDir);
        config.setBackupDir(data.backupDir);
        config.setAuthType(data.authType);
        config.setPrivateKeyPath(data.privateKeyPath);
        config.setPassphrase(data.passphrase);
        config.setChannelType(data.channelType);
        config.setJumpHost(data.jumpHost);
        config.setJumpPort(data.jumpPort);
        config.setJumpUsername(data.jumpUsername);
        config.setJumpAuthType(data.jumpAuthType);
        config.setJumpPassword(data.jumpPassword);
        config.setJumpPrivateKeyPath(data.jumpPrivateKeyPath);
        config.setJumpPassphrase(data.jumpPassphrase);
        config.setAgentRelayUrl(data.agentRelayUrl);
        config.setAgentId(data.agentId);
        config.setAgentToken(data.agentToken);
        return config;
    }

    private String validateImport(HostImportData data) {
        HostServerConfig config = toHostConfig(data);
        String error = HostEditDialog.validateHost(HostEditDialog.trim(config.getEnv()), HostEditDialog.trim(config.getIp()),
                HostEditDialog.trim(config.getPort()), HostEditDialog.trim(config.getUsername()), config.getPassword(),
                HostEditDialog.trim(config.getBaseDir()), HostEditDialog.trim(config.getBackupDir()),
                config.getAuthType(), config.getPrivateKeyPath());
        if (error == null) {
            error = HostEditDialog.validateChannel(config.isAgentChannel(), config.hasJumpConfig(),
                    HostEditDialog.trim(config.getJumpHost()), HostEditDialog.trim(config.getJumpPort()),
                    HostEditDialog.trim(config.getJumpUsername()), config.isJumpKeyAuth(),
                    config.getJumpPassword(), config.getJumpPrivateKeyPath(), config.getAgentRelayUrl(),
                    HostEditDialog.trim(config.getAgentId()), config.getAgentToken());
        }
        return error;
    }

    private static final class ImportResult {
        private int imported;
        private int skipped;
        private int failed;
        private final List<String> errors = new ArrayList<>();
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
        String authType;
        String privateKeyPath;
        String passphrase;
        String channelType;
        String jumpHost;
        String jumpPort;
        String jumpUsername;
        String jumpAuthType;
        String jumpPassword;
        String jumpPrivateKeyPath;
        String jumpPassphrase;
        String agentRelayUrl;
        String agentId;
        String agentToken;
        String validationError;
    }
}
