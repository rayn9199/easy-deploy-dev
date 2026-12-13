package com.easy.deploy.ui.component.menu.credential;

import com.easy.deploy.ui.theme.EasyTheme;

import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.core.reader.beans.config.RepoCredentialConfig;
import com.easy.deploy.core.reader.manager.db.RepoCredentialDAO;
import com.easy.deploy.core.reader.security.RSAUtils;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Modality;
import javafx.stage.Stage;
import org.springframework.context.ApplicationContext;
import org.springframework.context.support.ClassPathXmlApplicationContext;

import java.util.List;

public class RepoCredentialSettingMenu {

    private final Stage ownerStage;
    private TableView<RepoCredentialConfig> tableView;
    private ObservableList<RepoCredentialConfig> credentialList;
    private final RepoCredentialDAO repoCredentialDAO;

    public RepoCredentialSettingMenu(Stage ownerStage, RepoCredentialDAO repoCredentialDAO) {
        this.ownerStage = ownerStage;
        this.repoCredentialDAO = repoCredentialDAO;
    }

    public void popupSettingMenu() {
        // 创建一个新的窗口（Stage）
        Stage settingsStage = new Stage();

        // 设置窗口的标题
        settingsStage.setTitle(Messages.get("credential.manager.title"));

        // 设置窗口为模态窗口（阻塞主窗口的交互）
        settingsStage.initModality(Modality.WINDOW_MODAL);
        settingsStage.initOwner(ownerStage); // 设置父窗口为主窗口

        // 设置界面的内容
        VBox layout = new VBox(10);
        layout.setPadding(new Insets(20));

        // 创建表格视图显示凭证列表
        tableView = new TableView<>();
        tableView.setPrefHeight(300);

        // 创建表格列
        TableColumn<RepoCredentialConfig, Integer> idCol = new TableColumn<>("ID");
        idCol.setCellValueFactory(cellData -> 
            new javafx.beans.property.SimpleIntegerProperty(cellData.getValue().getId()).asObject());

        TableColumn<RepoCredentialConfig, String> repoTypeCol = new TableColumn<>(Messages.get("credential.column.type"));
        repoTypeCol.setCellValueFactory(cellData -> 
            new javafx.beans.property.SimpleStringProperty(cellData.getValue().getRepoType()));

        TableColumn<RepoCredentialConfig, String> usernameCol = new TableColumn<>(Messages.get("credential.column.username"));
        usernameCol.setCellValueFactory(cellData -> 
            new javafx.beans.property.SimpleStringProperty(cellData.getValue().getUsername()));

        TableColumn<RepoCredentialConfig, String> descCol = new TableColumn<>(Messages.get("credential.column.description"));
        descCol.setCellValueFactory(cellData -> 
            new javafx.beans.property.SimpleStringProperty(cellData.getValue().getDescription()));

        tableView.getColumns().addAll(idCol, repoTypeCol, usernameCol, descCol);

        // 加载凭证数据
        loadCredentialData();

        // 创建按钮面板
        HBox buttonBox = new HBox(10);
        Button addButton = new Button(Messages.get("common.add"));
        Button editButton = new Button(Messages.get("common.edit"));
        Button deleteButton = new Button(Messages.get("common.delete"));
        Button closeButton = new Button(Messages.get("common.close"));

        buttonBox.getChildren().addAll(addButton, editButton, deleteButton, closeButton);

        // 添加组件到布局
        layout.getChildren().addAll(new Label(Messages.get("credential.list.label")), tableView, buttonBox);

        // 新增凭证事件
        addButton.setOnAction(event -> showCredentialEditDialog(null, settingsStage));

        // 修改凭证事件
        editButton.setOnAction(event -> {
            RepoCredentialConfig selectedCredential = tableView.getSelectionModel().getSelectedItem();
            if (selectedCredential != null) {
                showCredentialEditDialog(selectedCredential, settingsStage);
            } else {
                showAlert(Alert.AlertType.WARNING, Messages.get("common.warning"), Messages.get("credential.warn.selectToEdit"));
            }
        });

        // 删除凭证事件
        deleteButton.setOnAction(event -> {
            RepoCredentialConfig selectedCredential = tableView.getSelectionModel().getSelectedItem();
            if (selectedCredential != null) {
                Alert confirmAlert = com.easy.deploy.ui.component.common.EasyAlert.create(Alert.AlertType.CONFIRMATION);
                confirmAlert.setTitle(Messages.get("credential.delete.confirmTitle"));
                confirmAlert.setHeaderText(null);
                confirmAlert.setContentText(Messages.get("credential.delete.confirmText", selectedCredential.getUsername(), selectedCredential.getRepoType()));

                var result = confirmAlert.showAndWait();
                if (result.isPresent() && result.get() == ButtonType.OK) {
                    try {
                        repoCredentialDAO.deleteById(selectedCredential.getId());

                        // 刷新列表
                        loadCredentialData();
                        showAlert(Alert.AlertType.INFORMATION, Messages.get("common.success"), Messages.get("credential.delete.success"));
                    } catch (Exception e) {
                        showAlert(Alert.AlertType.ERROR, Messages.get("common.error"), Messages.get("credential.delete.failed", e.getMessage()));
                    }
                }
            } else {
                showAlert(Alert.AlertType.WARNING, Messages.get("common.warning"), Messages.get("credential.warn.selectToDelete"));
            }
        });

        // 关闭按钮事件
        closeButton.setOnAction(event -> settingsStage.close());

        // 双击行事件 - 编辑选中的凭证
        tableView.setRowFactory(tv -> {
            TableRow<RepoCredentialConfig> row = new TableRow<>();
            row.setOnMouseClicked(event -> {
                if (event.getClickCount() == 2 && (!row.isEmpty())) {
                    RepoCredentialConfig rowData = row.getItem();
                    showCredentialEditDialog(rowData, settingsStage);
                }
            });
            return row;
        });

        // 创建场景和设置到窗口
        com.easy.deploy.ui.component.common.WindowChrome.installWithHeader(settingsStage, layout, 800, 500);

        // 显示设置窗口
        settingsStage.show();
    }

    /**
     * 加载凭证数据到表格
     */
    private void loadCredentialData() {
        List<RepoCredentialConfig> credentials = repoCredentialDAO.findAll();
        credentialList = FXCollections.observableArrayList(credentials);
        tableView.setItems(credentialList);
    }

    /**
     * 显示凭证编辑对话框
     */
    private void showCredentialEditDialog(RepoCredentialConfig credential, Stage parentStage) {
        Stage dialogStage = new Stage();
        dialogStage.setTitle(credential == null ? Messages.get("credential.dialog.addTitle") : Messages.get("credential.dialog.editTitle"));
        dialogStage.initModality(Modality.WINDOW_MODAL);
        dialogStage.initOwner(parentStage);

        // 创建对话框界面
        VBox dialogLayout = new VBox(10);
        dialogLayout.setPadding(new Insets(20));

        GridPane gridPane = new GridPane();
        gridPane.setHgap(10);
        gridPane.setVgap(10);

        // 仓库类型
        Label repoTypeLabel = new Label(Messages.get("credential.form.type"));
        ComboBox<String> repoTypeCombo = new ComboBox<>();
        repoTypeCombo.getItems().addAll("git", "svn");
        repoTypeCombo.setPromptText(Messages.get("credential.form.typePrompt"));
        if (credential != null) {
            repoTypeCombo.setValue(credential.getRepoType());
        }
        gridPane.add(repoTypeLabel, 0, 0);
        gridPane.add(repoTypeCombo, 1, 0);

        // 用户名
        Label usernameLabel = new Label(Messages.get("credential.form.username"));
        TextField usernameField = new TextField();
        usernameField.setPromptText(Messages.get("credential.form.usernamePrompt"));
        if (credential != null) {
            usernameField.setText(credential.getUsername());
        }
        gridPane.add(usernameLabel, 0, 1);
        gridPane.add(usernameField, 1, 1);

        // 密码
        Label passwordLabel = new Label(Messages.get("credential.form.password"));
        PasswordField passwordField = new PasswordField();
        passwordField.setPromptText(Messages.get("credential.form.passwordPrompt"));
        if (credential != null) {
            try {
                String decryptedPassword = RSAUtils.decrypt(credential.getPassword());
                passwordField.setText(decryptedPassword);
            } catch (Exception e) {
                passwordField.setText("");
            }
        }
        gridPane.add(passwordLabel, 0, 2);
        gridPane.add(passwordField, 1, 2);

        // 描述
        Label descLabel = new Label(Messages.get("credential.form.description"));
        TextField descField = new TextField();
        descField.setPromptText(Messages.get("credential.form.descriptionPrompt"));
        if (credential != null) {
            descField.setText(credential.getDescription());
        }
        gridPane.add(descLabel, 0, 3);
        gridPane.add(descField, 1, 3);

        // 创建按钮行
        HBox buttonBox = new HBox(10);
        Button saveButton = new Button(Messages.get("common.save"));
        Button cancelButton = new Button(Messages.get("common.cancel"));
        buttonBox.getChildren().addAll(saveButton, cancelButton);

        dialogLayout.getChildren().addAll(gridPane, buttonBox);

        com.easy.deploy.ui.component.common.WindowChrome.installWithHeader(dialogStage, dialogLayout, 500, 250);

        // 保存按钮事件
        saveButton.setOnAction(event -> {
            String repoType = repoTypeCombo.getValue();
            String username = usernameField.getText().trim();
            String password = passwordField.getText();
            String description = descField.getText().trim();

            // 验证仓库类型是否选择
            if (repoType == null || repoType.isEmpty()) {
                showAlert(Alert.AlertType.ERROR, Messages.get("common.error"), Messages.get("credential.validate.typeRequired"));
                return;
            }

            // 验证用户名是否为空
            if (username.isEmpty()) {
                showAlert(Alert.AlertType.ERROR, Messages.get("common.error"), Messages.get("credential.validate.usernameRequired"));
                return;
            }

            // 驗证密码是否为空
            if (password.isEmpty()) {
                showAlert(Alert.AlertType.ERROR, Messages.get("common.error"), Messages.get("credential.validate.passwordRequired"));
                return;
            }

            // 创建或更新凭证配置
            RepoCredentialConfig newCredential;
            if (credential == null) {
                newCredential = new RepoCredentialConfig();
            } else {
                newCredential = credential;
            }

            newCredential.setRepoType(repoType);
            newCredential.setUsername(username);
            try {
                newCredential.setPassword(RSAUtils.encrypt(password));
            } catch (Exception e) {
                showAlert(Alert.AlertType.ERROR, Messages.get("common.error"), Messages.get("credential.encryptFailed", e.getMessage()));
                return;
            }
            newCredential.setDescription(description.isEmpty() ? null : description);

            try {
                if (credential == null) {
                    // 新增
                    repoCredentialDAO.insert(newCredential);
                } else {
                    // 修改
                    repoCredentialDAO.update(newCredential);
                }

                // 刷新列表
                loadCredentialData();

                dialogStage.close();
                showAlert(Alert.AlertType.INFORMATION, Messages.get("common.success"), Messages.get("credential.save.success"));
            } catch (Exception e) {
                showAlert(Alert.AlertType.ERROR, Messages.get("common.error"), Messages.get("credential.save.failed", e.getMessage()));
            }
        });

        // 取消按钮事件
        cancelButton.setOnAction(event -> dialogStage.close());

        dialogStage.showAndWait();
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