package com.easy.deploy.ui.component.menu.repo;

import com.easy.deploy.ui.theme.EasyTheme;

import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.core.reader.beans.config.MultiRepositoryConfig;
import com.easy.deploy.core.reader.beans.config.RepositoryConfig;
import com.easy.deploy.core.reader.manager.MultiRepoManager;
import com.easy.deploy.core.reader.manager.db.RepoCredentialDAO;
import com.easy.deploy.core.reader.manager.idea.EasyIdeaProjectConfigManager;
import com.easy.deploy.core.reader.registry.ConfigRegistry;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 仓库配置的导出/导入
 */
class RepoImportExport {
    private static final Logger log = LoggerFactory.getLogger(RepoImportExport.class);

    private final Stage ownerStage;
    private final ConfigRegistry configRegistry;
    private final MultiRepoManager multiRepoManager;
    private final EasyIdeaProjectConfigManager easyIdeaProjectConfigManager;
    private final Runnable refreshCallback;

    RepoImportExport(Stage ownerStage, ConfigRegistry configRegistry, MultiRepoManager multiRepoManager,
                     EasyIdeaProjectConfigManager easyIdeaProjectConfigManager, Runnable refreshCallback) {
        this.ownerStage = ownerStage;
        this.configRegistry = configRegistry;
        this.multiRepoManager = multiRepoManager;
        this.easyIdeaProjectConfigManager = easyIdeaProjectConfigManager;
        this.refreshCallback = refreshCallback;
    }

    /**
     * 导出仓库配置到JSON文件
     */
    void exportRepos() {
        Map<String, MultiRepositoryConfig> repoConfigMap = configRegistry.getRepoConfigMap();
        if (repoConfigMap.isEmpty()) {
            EasyRepoSettingMenu.showAlert(Alert.AlertType.WARNING, Messages.get("repo.export.tipTitle"), Messages.get("repo.export.nothing"));
            return;
        }

        javafx.stage.FileChooser fileChooser = new javafx.stage.FileChooser();
        fileChooser.setTitle(Messages.get("repo.export.chooserTitle"));
        fileChooser.setInitialFileName("repos_export.json");
        fileChooser.getExtensionFilters().add(new javafx.stage.FileChooser.ExtensionFilter(Messages.get("repo.file.json"), "*.json"));

        // 导出凭证提醒：导出文件包含加密凭证，需妥善保管
        Alert credentialNotice = com.easy.deploy.ui.component.common.EasyAlert.create(Alert.AlertType.CONFIRMATION);
        credentialNotice.initOwner(ownerStage);
        credentialNotice.setTitle(Messages.get("repo.export.chooserTitle"));
        credentialNotice.setHeaderText(null);
        credentialNotice.setContentText(Messages.get("repo.export.credentialNotice"));
        if (credentialNotice.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) {
            return;
        }

        File file = fileChooser.showSaveDialog(ownerStage);
        if (file != null) {
            try {
                String json = buildExportJson(repoConfigMap);
                try (java.io.BufferedWriter writer = new java.io.BufferedWriter(new java.io.OutputStreamWriter(new java.io.FileOutputStream(file), java.nio.charset.StandardCharsets.UTF_8))) {
                    writer.write(json);
                }
                EasyRepoSettingMenu.showAlert(Alert.AlertType.INFORMATION, Messages.get("repo.export.successTitle"), Messages.get("repo.export.success", file.getAbsolutePath()));
            } catch (Exception e) {
                log.error(Messages.log("repo.log.exportFailed"), e);
                EasyRepoSettingMenu.showAlert(Alert.AlertType.ERROR, Messages.get("repo.export.failedTitle"), Messages.get("repo.export.failed", e.getMessage()));
            }
        }
    }

    /**
     * 构建导出的JSON字符串
     */
    private String buildExportJson(Map<String, MultiRepositoryConfig> configMap) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\n  \"repositories\": [\n");

        List<String> repos = new ArrayList<>(configMap.keySet());
        for (int i = 0; i < repos.size(); i++) {
            String repoName = repos.get(i);
            MultiRepositoryConfig config = configMap.get(repoName);
            RepositoryConfig repoConfig = config.getRepositoryConfig();

            sb.append("    {\n");
            sb.append("      \"repo\": \"").append(escapeJson(config.getRepo())).append("\",\n");
            sb.append("      \"type\": \"").append(escapeJson(config.getType())).append("\",\n");
            if (repoConfig != null) {
                sb.append("      \"localRepoRoot\": \"").append(escapeJson(repoConfig.getLocalRepoRoot())).append("\",\n");
                sb.append("      \"username\": \"").append(escapeJson(repoConfig.getUsername())).append("\",\n");
                sb.append("      \"password\": \"").append(escapeJson(repoConfig.getPassword())).append("\"\n");
            } else {
                sb.append("      \"localRepoRoot\": \"\",\n");
                sb.append("      \"username\": \"\",\n");
                sb.append("      \"password\": \"\"\n");
            }
            sb.append("    }").append(i < repos.size() - 1 ? ",\n" : "\n");
        }

        sb.append("  ],\n");

        // 添加仓库凭证配置
        try {
            RepoCredentialDAO dao = com.easy.deploy.util.SpringContextUtil.getBean(RepoCredentialDAO.class);
            List<com.easy.deploy.core.reader.beans.config.RepoCredentialConfig> credentials = dao.findAll();

            sb.append("  \"repoCredentials\": [\n");
            for (int i = 0; i < credentials.size(); i++) {
                com.easy.deploy.core.reader.beans.config.RepoCredentialConfig cred = credentials.get(i);
                sb.append("    {\n");
                sb.append("      \"id\": ").append(cred.getId() != null ? cred.getId() : "null").append(",\n");
                sb.append("      \"repoType\": \"").append(escapeJson(cred.getRepoType())).append("\",\n");
                sb.append("      \"username\": \"").append(escapeJson(cred.getUsername())).append("\",\n");
                sb.append("      \"password\": \"").append(escapeJson(cred.getPassword())).append("\",\n");
                sb.append("      \"description\": \"").append(escapeJson(cred.getDescription())).append("\"\n");
                sb.append("    }").append(i < credentials.size() - 1 ? ",\n" : "\n");
            }
            sb.append("  ]\n");
        } catch (Exception e) {
            log.error(Messages.log("repo.log.credentialLoadFailed"), e);
            sb.append("  \"repoCredentials\": []\n");
        }

        sb.append("}");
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
     * 从JSON文件导入仓库配置
     */
    void importRepos() {
        javafx.stage.FileChooser fileChooser = new javafx.stage.FileChooser();
        fileChooser.setTitle(Messages.get("repo.import.chooserTitle"));
        fileChooser.getExtensionFilters().add(new javafx.stage.FileChooser.ExtensionFilter(Messages.get("repo.file.json"), "*.json"));

        File file = fileChooser.showOpenDialog(ownerStage);
        if (file != null) {
            try {
                String json = readFileContent(file);
                ImportData importData = parseImportJson(json);

                if (importData.repos.isEmpty() && importData.credentials.isEmpty()) {
                    EasyRepoSettingMenu.showAlert(Alert.AlertType.WARNING, Messages.get("repo.import.tipTitle"), Messages.get("repo.import.nothing"));
                    return;
                }

                // 显示导入预览对话框
                showImportPreviewDialog(importData);

            } catch (Exception e) {
                log.error(Messages.log("repo.log.importFailed"), e);
                EasyRepoSettingMenu.showAlert(Alert.AlertType.ERROR, Messages.get("repo.import.failedTitle"), Messages.get("repo.import.failed", e.getMessage()));
            }
        }
    }

    private String readFileContent(File file) throws IOException {
        StringBuilder content = new StringBuilder();
        try (java.io.BufferedReader reader = new java.io.BufferedReader(new java.io.InputStreamReader(new java.io.FileInputStream(file), java.nio.charset.StandardCharsets.UTF_8))) {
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
    private ImportData parseImportJson(String json) {
        ImportData result = new ImportData();

        // 查找repositories数组
        int reposStart = json.indexOf("\"repositories\"");
        if (reposStart != -1) {
            String reposArrayStr = json.substring(reposStart);
            int arrayStart = reposArrayStr.indexOf("[");
            int arrayEnd = reposArrayStr.lastIndexOf("]");
            if (arrayStart != -1 && arrayEnd != -1) {
                String reposArray = reposArrayStr.substring(arrayStart + 1, arrayEnd);

                // 按仓库分割
                int depth = 0;
                int start = 0;
                List<String> repoBlocks = new ArrayList<>();
                for (int i = 0; i < reposArray.length(); i++) {
                    char c = reposArray.charAt(i);
                    if (c == '{') depth++;
                    else if (c == '}') {
                        depth--;
                        if (depth == 0) {
                            repoBlocks.add(reposArray.substring(start, i + 1).trim());
                            start = i + 1;
                        }
                    }
                }

                for (String repoBlock : repoBlocks) {
                    RepoImportData data = new RepoImportData();
                    data.repo = extractJsonValue(repoBlock, "repo");
                    data.type = extractJsonValue(repoBlock, "type");
                    data.localRepoRoot = extractJsonValue(repoBlock, "localRepoRoot");
                    data.username = extractJsonValue(repoBlock, "username");
                    data.password = extractJsonValue(repoBlock, "password");

                    if (data.repo != null && !data.repo.isEmpty()) {
                        result.repos.add(data);
                    }
                }
            }
        }

        // 查找repoCredentials数组
        int credsStart = json.indexOf("\"repoCredentials\"");
        if (credsStart != -1) {
            String credsArrayStr = json.substring(credsStart);
            int arrayStart = credsArrayStr.indexOf("[");
            int arrayEnd = credsArrayStr.lastIndexOf("]");
            if (arrayStart != -1 && arrayEnd != -1) {
                String credsArray = credsArrayStr.substring(arrayStart + 1, arrayEnd);

                // 按凭证分割
                int depth = 0;
                int start = 0;
                List<String> credBlocks = new ArrayList<>();
                for (int i = 0; i < credsArray.length(); i++) {
                    char c = credsArray.charAt(i);
                    if (c == '{') depth++;
                    else if (c == '}') {
                        depth--;
                        if (depth == 0) {
                            credBlocks.add(credsArray.substring(start, i + 1).trim());
                            start = i + 1;
                        }
                    }
                }

                for (String credBlock : credBlocks) {
                    CredentialImportData data = new CredentialImportData();
                    data.id = extractJsonIntValue(credBlock, "id");
                    data.repoType = extractJsonValue(credBlock, "repoType");
                    data.username = extractJsonValue(credBlock, "username");
                    data.password = extractJsonValue(credBlock, "password");
                    data.description = extractJsonValue(credBlock, "description");

                    if (data.username != null && !data.username.isEmpty()) {
                        result.credentials.add(data);
                    }
                }
            }
        }

        return result;
    }

    /**
     * 提取JSON中的整数值
     */
    private Integer extractJsonIntValue(String json, String key) {
        String searchKey = "\"" + key + "\"";
        int keyIndex = json.indexOf(searchKey);
        if (keyIndex == -1) return null;

        int colonIndex = json.indexOf(":", keyIndex);
        if (colonIndex == -1) return null;

        int valueStart = colonIndex + 1;
        while (valueStart < json.length() && Character.isWhitespace(json.charAt(valueStart))) {
            valueStart++;
        }

        if (json.charAt(valueStart) == ':') {
            valueStart++;
        }

        while (valueStart < json.length() && Character.isWhitespace(json.charAt(valueStart))) {
            valueStart++;
        }

        if (json.charAt(valueStart) == 'n') { // null
            return null;
        }

        int valueEnd = valueStart;
        while (valueEnd < json.length() && (Character.isDigit(json.charAt(valueEnd)) || json.charAt(valueEnd) == '-')) {
            valueEnd++;
        }

        if (valueStart < valueEnd) {
            try {
                return Integer.parseInt(json.substring(valueStart, valueEnd));
            } catch (NumberFormatException e) {
                return null;
            }
        }

        return null;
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
    private void showImportPreviewDialog(ImportData importData) {
        Stage previewStage = new Stage();
        previewStage.setTitle(Messages.get("repo.import.previewTitle"));
        previewStage.initModality(Modality.WINDOW_MODAL);
        previewStage.initOwner(ownerStage);

        VBox content = new VBox(10);
        content.setPadding(new Insets(15));

        Label infoLabel = new Label(Messages.get("repo.import.previewInfo", importData.repos.size(), importData.credentials.size()));
        infoLabel.setStyle("-fx-font-weight: bold;");

        // 创建TabPane来分别显示仓库和凭证配置
        TabPane tabPane = new TabPane();

        // 仓库配置标签页
        if (!importData.repos.isEmpty()) {
            Tab repoTab = new Tab(Messages.get("repo.import.tabRepos"));
            TableView<RepoImportData> repoTable = new TableView<>();
            repoTable.setPrefHeight(200);

            TableColumn<RepoImportData, String> repoCol = new TableColumn<>(Messages.get("repo.column.name"));
            repoCol.setCellValueFactory(c -> new javafx.beans.property.SimpleStringProperty(c.getValue().repo));
            repoCol.setPrefWidth(120);

            TableColumn<RepoImportData, String> typeCol = new TableColumn<>(Messages.get("repo.column.type"));
            typeCol.setCellValueFactory(c -> new javafx.beans.property.SimpleStringProperty(c.getValue().type));
            typeCol.setPrefWidth(80);

            TableColumn<RepoImportData, String> dirCol = new TableColumn<>(Messages.get("repo.column.localDir"));
            dirCol.setCellValueFactory(c -> new javafx.beans.property.SimpleStringProperty(c.getValue().localRepoRoot));
            dirCol.setPrefWidth(200);

            repoTable.getColumns().addAll(repoCol, typeCol, dirCol);
            repoTable.setItems(FXCollections.observableArrayList(importData.repos));

            repoTab.setContent(repoTable);
            repoTab.setClosable(false);
            tabPane.getTabs().add(repoTab);
        }

        // 凭证配置标签页
        if (!importData.credentials.isEmpty()) {
            Tab credTab = new Tab(Messages.get("repo.import.tabCredentials"));
            TableView<CredentialImportData> credTable = new TableView<>();
            credTable.setPrefHeight(200);

            TableColumn<CredentialImportData, String> credTypeCol = new TableColumn<>(Messages.get("credential.column.type"));
            credTypeCol.setCellValueFactory(c -> new javafx.beans.property.SimpleStringProperty(c.getValue().repoType));
            credTypeCol.setPrefWidth(80);

            TableColumn<CredentialImportData, String> credUserCol = new TableColumn<>(Messages.get("credential.column.username"));
            credUserCol.setCellValueFactory(c -> new javafx.beans.property.SimpleStringProperty(c.getValue().username));
            credUserCol.setPrefWidth(100);

            TableColumn<CredentialImportData, String> credDescCol = new TableColumn<>(Messages.get("credential.column.description"));
            credDescCol.setCellValueFactory(c -> new javafx.beans.property.SimpleStringProperty(c.getValue().description));
            credDescCol.setPrefWidth(150);

            credTable.getColumns().addAll(credTypeCol, credUserCol, credDescCol);
            credTable.setItems(FXCollections.observableArrayList(importData.credentials));

            credTab.setContent(credTable);
            credTab.setClosable(false);
            tabPane.getTabs().add(credTab);
        }

        // 导入选项
        VBox optionsBox = new VBox(5);
        CheckBox skipRepoExisting = new CheckBox(Messages.get("repo.import.skipExistingRepos"));
        skipRepoExisting.setSelected(true);
        CheckBox skipCredExisting = new CheckBox(Messages.get("repo.import.skipExistingCredentials"));
        skipCredExisting.setSelected(true);
        optionsBox.getChildren().addAll(skipRepoExisting, skipCredExisting);

        HBox buttonBox = new HBox(10);
        buttonBox.setAlignment(javafx.geometry.Pos.CENTER_RIGHT);

        Button confirmButton = new Button(Messages.get("repo.import.confirm"));
        confirmButton.getStyleClass().add(com.easy.deploy.ui.theme.EasyTheme.BTN_PRIMARY);
        confirmButton.setOnAction(e -> {
            executeImport(importData, skipRepoExisting.isSelected(), skipCredExisting.isSelected());
            previewStage.close();
        });

        Button cancelButton = new Button(Messages.get("common.cancel"));
        cancelButton.setOnAction(e -> previewStage.close());

        buttonBox.getChildren().addAll(confirmButton, cancelButton);

        content.getChildren().addAll(infoLabel, tabPane, optionsBox, buttonBox);

        com.easy.deploy.ui.component.common.WindowChrome.installWithHeader(previewStage, content, 600, 500);
        previewStage.show();
    }

    /**
     * 执行导入操作
     */
    private void executeImport(ImportData importData, boolean skipRepoExisting, boolean skipCredExisting) {
        int repoImported = 0;
        int repoSkipped = 0;
        int credImported = 0;
        int credSkipped = 0;

        Map<String, MultiRepositoryConfig> existingConfig = configRegistry.getRepoConfigMap();

        // 导入仓库配置
        for (RepoImportData data : importData.repos) {
            // 检查是否已存在
            boolean exists = false;
            if (skipRepoExisting) {
                if (existingConfig.containsKey(data.repo)) {
                    exists = true;
                }
            }

            if (exists) {
                repoSkipped++;
                continue;
            }

            // 创建新的仓库配置
            try {
                MultiRepositoryConfig newRepo = new MultiRepositoryConfig();
                newRepo.setRepo(data.repo);
                newRepo.setType(data.type);

                RepositoryConfig repoConfig = new RepositoryConfig();
                repoConfig.setLocalRepoRoot(data.localRepoRoot);
                repoConfig.setUsername(data.username);
                repoConfig.setPassword(data.password);
                newRepo.setRepositoryConfig(repoConfig);

                // 保存到数据库：保存与切换工作区解耦，导入不隐式切换当前仓库
                multiRepoManager.saveOrUpdate(newRepo);

                // 刷新 IDEA 项目配置
                if (easyIdeaProjectConfigManager != null) {
                    easyIdeaProjectConfigManager.refresh();
                }

                // 更新配置映射
                Map<String, MultiRepositoryConfig> repoConfigMap = configRegistry.getRepoConfigMap();
                repoConfigMap.put(newRepo.getRepo(), newRepo);

                repoImported++;
            } catch (Exception e) {
                log.error(Messages.log("repo.log.importRepoFailed"), data.repo, e);
            }
        }

        // 导入凭证配置
        if (!importData.credentials.isEmpty()) {
            try {
                RepoCredentialDAO dao = com.easy.deploy.util.SpringContextUtil.getBean(RepoCredentialDAO.class);

                for (CredentialImportData data : importData.credentials) {
                    // 检查是否已存在
                    boolean exists = false;
                    if (skipCredExisting) {
                        // 根据用户名和仓库类型查找是否已存在
                        List<com.easy.deploy.core.reader.beans.config.RepoCredentialConfig> existingCreds =
                            dao.findByRepoType(data.repoType);
                        for (com.easy.deploy.core.reader.beans.config.RepoCredentialConfig existingCred : existingCreds) {
                            if (existingCred.getUsername().equals(data.username)) {
                                exists = true;
                                break;
                            }
                        }
                    }

                    if (exists) {
                        credSkipped++;
                        continue;
                    }

                    // 创建新的凭证配置
                    try {
                        com.easy.deploy.core.reader.beans.config.RepoCredentialConfig newCred =
                            new com.easy.deploy.core.reader.beans.config.RepoCredentialConfig();
                        newCred.setRepoType(data.repoType);
                        newCred.setUsername(data.username);
                        newCred.setPassword(data.password);
                        newCred.setDescription(data.description);

                        // 保存到数据库
                        dao.insert(newCred);
                        credImported++;
                    } catch (Exception e) {
                        log.error(Messages.log("repo.log.importCredentialFailed"), data.username, e);
                    }
                }
            } catch (Exception e) {
                log.error(Messages.log("repo.log.credentialDaoFailed"), e);
            }
        }

        refreshCallback.run(); // 刷新列表

        String message = Messages.get("repo.import.result", repoImported, repoSkipped, credImported, credSkipped);
        EasyRepoSettingMenu.showAlert(Alert.AlertType.INFORMATION, Messages.get("repo.import.resultTitle"), message);
    }

    /**
     * 导入数据临时类
     */
    private static class RepoImportData {
        String repo;
        String type;
        String localRepoRoot;
        String username;
        String password;
    }

    /**
     * 凭证导入数据临时类
     */
    private static class CredentialImportData {
        Integer id;
        String repoType;
        String username;
        String password;
        String description;
    }

    /**
     * 总体导入数据类
     */
    private static class ImportData {
        List<RepoImportData> repos = new ArrayList<>();
        List<CredentialImportData> credentials = new ArrayList<>();
    }
}
