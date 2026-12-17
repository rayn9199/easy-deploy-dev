package com.easy.deploy.ui.component.menu.host;

import com.easy.deploy.ui.theme.EasyTheme;

import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.easy.deploy.core.reader.beans.config.MultiEnvHostServerConfig;
import com.easy.deploy.core.reader.manager.MultiEnvManager;
import com.easy.deploy.core.reader.registry.ConfigRegistry;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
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
import java.util.Objects;

/**
 * 服务器配置的导出/导入
 */
class HostImportExport {
    private static final Logger log = LoggerFactory.getLogger(HostImportExport.class);

    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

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
    static String buildExportJson(Map<String, MultiEnvHostServerConfig> configMap) throws IOException {
        ObjectNode root = JSON.createObjectNode();
        ArrayNode environments = root.putArray("environments");
        for (var entry : configMap.entrySet()) {
            ObjectNode environment = environments.addObject();
            environment.put("env", entry.getKey());
            ArrayNode hosts = environment.putArray("hosts");
            List<HostServerConfig> configs = entry.getValue().getHostServerConfigList();
            if (configs == null) continue;
            for (HostServerConfig host : configs) {
                ObjectNode item = hosts.addObject();
                item.put("displayName", Objects.toString(host.getDisplayName(), ""));
                item.put("ip", Objects.toString(host.getIp(), ""));
                item.put("port", Objects.toString(host.getPort(), ""));
                item.put("username", Objects.toString(host.getUsername(), ""));
                item.put("password", Objects.toString(host.getPassword(), ""));
                item.put("baseDir", Objects.toString(host.getBaseDir(), ""));
                item.put("backupDir", Objects.toString(host.getBackupDir(), ""));
                item.put("authType", Objects.toString(host.getAuthType(), ""));
                item.put("privateKeyPath", Objects.toString(host.getPrivateKeyPath(), ""));
                item.put("passphrase", Objects.toString(host.getPassphrase(), ""));
                item.put("channelType", Objects.toString(host.getChannelType(), ""));
                item.put("jumpHost", Objects.toString(host.getJumpHost(), ""));
                item.put("jumpPort", Objects.toString(host.getJumpPort(), ""));
                item.put("jumpUsername", Objects.toString(host.getJumpUsername(), ""));
                item.put("jumpAuthType", Objects.toString(host.getJumpAuthType(), ""));
                item.put("jumpPassword", Objects.toString(host.getJumpPassword(), ""));
                item.put("jumpPrivateKeyPath", Objects.toString(host.getJumpPrivateKeyPath(), ""));
                item.put("jumpPassphrase", Objects.toString(host.getJumpPassphrase(), ""));
                item.put("agentRelayUrl", Objects.toString(host.getAgentRelayUrl(), ""));
                item.put("agentId", Objects.toString(host.getAgentId(), ""));
                item.put("agentToken", Objects.toString(host.getAgentToken(), ""));
                item.put("allowLegacyRsaHostKey", host.isAllowLegacyRsaHostKey());
                item.put("jumpAllowLegacyRsaHostKey", host.isJumpAllowLegacyRsaHostKey());
            }
        }
        return JSON.writerWithDefaultPrettyPrinter().writeValueAsString(root);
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
    static List<HostImportData> parseImportJson(String json) throws IOException {
        List<HostImportData> result = new ArrayList<>();
        JsonNode environments = JSON.readTree(json).path("environments");
        if (!environments.isArray()) return result;
        for (JsonNode environment : environments) {
            String env = environment.path("env").asText(null);
            if (env == null || env.isEmpty() || !environment.path("hosts").isArray()) continue;
            for (JsonNode host : environment.path("hosts")) {
                HostImportData data = new HostImportData();
                data.env = env;
                data.displayName = host.path("displayName").asText(null);
                data.ip = host.path("ip").asText(null);
                data.port = host.path("port").asText(null);
                data.username = host.path("username").asText(null);
                data.password = host.path("password").asText(null);
                data.baseDir = host.path("baseDir").asText(null);
                data.backupDir = host.path("backupDir").asText(null);
                data.authType = host.path("authType").asText(null);
                data.privateKeyPath = host.path("privateKeyPath").asText(null);
                data.passphrase = host.path("passphrase").asText(null);
                data.channelType = host.path("channelType").asText(null);
                data.jumpHost = host.path("jumpHost").asText(null);
                data.jumpPort = host.path("jumpPort").asText(null);
                data.jumpUsername = host.path("jumpUsername").asText(null);
                data.jumpAuthType = host.path("jumpAuthType").asText(null);
                data.jumpPassword = host.path("jumpPassword").asText(null);
                data.jumpPrivateKeyPath = host.path("jumpPrivateKeyPath").asText(null);
                data.jumpPassphrase = host.path("jumpPassphrase").asText(null);
                data.agentRelayUrl = host.path("agentRelayUrl").asText(null);
                data.agentId = host.path("agentId").asText(null);
                data.agentToken = host.path("agentToken").asText(null);
                // Only JSON true opts in. Missing fields and strings must keep standard mode.
                data.allowLegacyRsaHostKey = host.path("allowLegacyRsaHostKey").booleanValue();
                data.jumpAllowLegacyRsaHostKey = host.path("jumpAllowLegacyRsaHostKey").booleanValue();
                if (data.ip != null && !data.ip.isEmpty()) result.add(data);
            }
        }
        return result;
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
        boolean showLegacy = importDataList.stream().anyMatch(item -> !legacyScope(item).isEmpty());
        if (showLegacy) {
            TableColumn<HostImportData, String> legacy = new TableColumn<>(Messages.get("host.import.column.legacyRsa"));
            legacy.setCellValueFactory(c -> new SimpleStringProperty(legacyScope(c.getValue())));
            legacy.setPrefWidth(160);
            previewTable.getColumns().add(4, legacy);
        }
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

        content.getChildren().addAll(infoLabel, previewTable);
        if (showLegacy) {
            Label warning = new Label(Messages.get("host.ssh.warning"));
            warning.getStyleClass().addAll("status-box", "warning");
            warning.setWrapText(true);
            content.getChildren().add(warning);
        }
        content.getChildren().addAll(skipExisting, buttonBox);

        com.easy.deploy.ui.component.common.WindowChrome.installWithHeader(previewStage, content, 850, showLegacy ? 520 : 440);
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

    static HostServerConfig toHostConfig(HostImportData data) {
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
        config.setAllowLegacyRsaHostKey(!config.isAgentChannel() && data.allowLegacyRsaHostKey);
        config.setJumpAllowLegacyRsaHostKey(!config.isAgentChannel() && config.hasJumpConfig()
                && data.jumpAllowLegacyRsaHostKey);
        return config;
    }

    static String legacyScope(HostImportData data) {
        HostServerConfig host = toHostConfig(data);
        if (host.isAllowLegacyRsaHostKey() && host.isJumpAllowLegacyRsaHostKey()) {
            return Messages.get("host.import.legacyBoth");
        }
        if (host.isAllowLegacyRsaHostKey()) return Messages.get("host.ssh.target");
        if (host.isJumpAllowLegacyRsaHostKey()) return Messages.get("host.ssh.jump");
        return "";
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
    static class HostImportData {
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
        boolean allowLegacyRsaHostKey;
        boolean jumpAllowLegacyRsaHostKey;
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
