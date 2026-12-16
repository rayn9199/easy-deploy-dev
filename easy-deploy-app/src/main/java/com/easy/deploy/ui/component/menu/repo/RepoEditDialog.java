package com.easy.deploy.ui.component.menu.repo;

import com.easy.deploy.ui.theme.EasyTheme;

import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.core.reader.beans.config.MultiRepositoryConfig;
import com.easy.deploy.core.reader.beans.config.RepoCredentialConfig;
import com.easy.deploy.core.reader.beans.config.RepositoryConfig;
import com.easy.deploy.core.reader.constant.EasyRepoConstant;
import com.easy.deploy.core.reader.factory.EasyRepoReaderFactory;
import com.easy.deploy.core.reader.manager.MultiRepoManager;
import com.easy.deploy.core.reader.manager.db.RepoCredentialDAO;
import com.easy.deploy.core.reader.manager.idea.EasyIdeaProjectConfigManager;
import com.easy.deploy.core.reader.registry.ConfigRegistry;
import com.easy.deploy.core.reader.security.RSAUtils;
import com.easy.deploy.core.reader.util.EasyRepoUtils;
import com.easy.deploy.core.repo.ILocalRepositoryReader;
import com.easy.deploy.core.repo.bean.LocalRepoInfo;
import javafx.geometry.Insets;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;

/**
 * 仓库新增/编辑对话框
 */
class RepoEditDialog {
    private static final Logger log = LoggerFactory.getLogger(RepoEditDialog.class);

    private final RepoCredentialDAO repoCredentialDAO;
    private final ConfigRegistry configRegistry;
    private final MultiRepoManager multiRepoManager;
    private final EasyIdeaProjectConfigManager easyIdeaProjectConfigManager;
    private final Runnable refreshCallback;
    private final java.util.function.Consumer<MultiRepositoryConfig> useForWorkspaceCallback;

    RepoEditDialog(RepoCredentialDAO repoCredentialDAO, ConfigRegistry configRegistry,
                   MultiRepoManager multiRepoManager, EasyIdeaProjectConfigManager easyIdeaProjectConfigManager,
                   Runnable refreshCallback,
                   java.util.function.Consumer<MultiRepositoryConfig> useForWorkspaceCallback) {
        this.repoCredentialDAO = repoCredentialDAO;
        this.configRegistry = configRegistry;
        this.multiRepoManager = multiRepoManager;
        this.easyIdeaProjectConfigManager = easyIdeaProjectConfigManager;
        this.refreshCallback = refreshCallback;
        this.useForWorkspaceCallback = useForWorkspaceCallback;
    }

    /**
     * 显示仓库编辑对话框
     */
    void show(MultiRepositoryConfig repo, Stage parentStage) {
        Stage dialogStage = new Stage();
        dialogStage.setTitle(repo == null ? Messages.get("repo.dialog.addTitle") : Messages.get("repo.dialog.editTitle"));
        dialogStage.initModality(Modality.WINDOW_MODAL);
        dialogStage.initOwner(parentStage);
        dialogStage.initStyle(javafx.stage.StageStyle.UNDECORATED);

        VBox dialogLayout = new VBox(16);
        dialogLayout.setPadding(new Insets(24));
        dialogLayout.getStyleClass().add("dialog-root");

        GridPane gridPane = new GridPane();
        gridPane.setHgap(16);
        gridPane.setVgap(12);
        javafx.scene.layout.ColumnConstraints labelColumn = new javafx.scene.layout.ColumnConstraints(156);
        javafx.scene.layout.ColumnConstraints fieldColumn = new javafx.scene.layout.ColumnConstraints();
        fieldColumn.setHgrow(javafx.scene.layout.Priority.ALWAYS);
        fieldColumn.setFillWidth(true);
        gridPane.getColumnConstraints().addAll(labelColumn, fieldColumn);

        // 仓库名称
        Label repoNameLabel = new Label(Messages.get("repo.form.name"));
        TextField repoNameField = new TextField();
        repoNameField.setPromptText(Messages.get("repo.form.namePrompt"));
        if (repo != null) {
            repoNameField.setText(repo.getRepo());
        }
        gridPane.add(repoNameLabel, 0, 1);
        gridPane.add(repoNameField, 1, 1);

        // 本地仓库目录
        Label localDirLabel = new Label(Messages.get("repo.form.localDir"));
        TextField localDirField = new TextField();
        localDirField.setEditable(false); // 设置为不可手动编辑
        Button selectDirButton = new Button(Messages.get("repo.form.selectDir"));
        gridPane.add(localDirLabel, 0, 0);
        gridPane.add(localDirField, 1, 0);
        gridPane.add(selectDirButton, 2, 0);

        // 仓库类型
        Label repoTypeLabel = new Label(Messages.get("repo.form.type"));
        Label repoTypeText = new Label("Git / SVN");
        repoTypeText.getStyleClass().addAll("tag", "info");
        gridPane.add(repoTypeLabel, 0, 2);
        gridPane.add(repoTypeText, 1, 2);

        // 用户名
        Label usernameLabel = new Label(Messages.get("repo.form.username"));
        TextField usernameField = new TextField();
        gridPane.add(usernameLabel, 0, 3);
        gridPane.add(usernameField, 1, 3);

        // 密码
        Label passwordLabel = new Label(Messages.get("repo.form.password"));
        PasswordField passwordField = new PasswordField();
        Label passwordFailedLabel = new Label();
        passwordFailedLabel.getStyleClass().add("text-error");
        passwordField.textProperty().addListener((obs, oldValue, newValue) -> {
            passwordFailedLabel.setText("");
        });
        passwordField.setMinWidth(220);
        gridPane.add(passwordLabel, 0, 4);
        gridPane.add(passwordField, 1, 4);
        gridPane.add(passwordFailedLabel, 2, 4);

        // 如果是修改模式，填充现有数据；已保存的密码不回填明文，不修改则保留
        if (repo != null) {
            RepositoryConfig repoConfig = repo.getRepositoryConfig();
            if (repoConfig != null) {
                localDirField.setText(repoConfig.getLocalRepoRoot());
                usernameField.setText(repoConfig.getUsername());
                if (repoConfig.getPassword() != null && !repoConfig.getPassword().isEmpty()) {
                    passwordField.setPromptText(Messages.get("repo.form.savedSecret"));
                }
            }
            repoTypeText.setText(repo.getType());
        }

        // 根据仓库类型显示/隐藏用户名和密码字段
        if (repo == null || EasyRepoConstant.REPO_TYPE_GIT.equals(repo.getType())) {
            hideControls(usernameLabel, usernameField, passwordLabel, passwordField, passwordFailedLabel);
        } else {
            showControls(usernameLabel, usernameField, passwordLabel, passwordField, passwordFailedLabel);
        }

        // 选择目录按钮事件
        selectDirButton.setOnAction(event -> {
            DirectoryChooser directoryChooser = new DirectoryChooser();
            if (localDirField.getText() != null && !localDirField.getText().isEmpty()) {
                File file = new File(localDirField.getText());
                if (file.exists()) {
                    directoryChooser.setInitialDirectory(file);
                }
            }
            directoryChooser.setTitle(Messages.get("repo.form.chooseDirTitle"));
            File selectedDirectory = directoryChooser.showDialog(dialogStage);
            if (selectedDirectory != null) {
                String localDir = selectedDirectory.getAbsolutePath();
                localDirField.setText(localDir);

                // 如果是新增模式且仓库名称为空，则自动填充仓库名称为目录名
                if (repo == null && repoNameField.getText().isEmpty()) {
                    String dirName = new File(localDir).getName();
                    repoNameField.setText(dirName);
                }

                String repoType = EasyRepoUtils.repoType(localDir);
                if (EasyRepoConstant.REPO_TYPE_NONE.equals(repoType)) {
                    repoTypeText.setText(Messages.get("repo.form.typeUnknown"));
                    localDirField.clear();
                    return;
                } else {
                    repoTypeText.setText(repoType);
                    // 根据仓库类型显示/隐藏用户名和密码字段
                    if (EasyRepoConstant.REPO_TYPE_GIT.equals(repoType)) {
                        hideControls(usernameLabel, usernameField, passwordLabel, passwordField, passwordFailedLabel);
                        // Git仓库通常不需要用户名和密码，因此不显示凭证选择对话框
                    } else {
                        showControls(usernameLabel, usernameField, passwordLabel, passwordField, passwordFailedLabel);
                        // 尝试从凭证设置中获取对应类型(svn)的凭证，让用户选择
                        if (repoCredentialDAO != null) {
                            try {
                                List<RepoCredentialConfig> credentials = repoCredentialDAO.findByRepoType("svn");
                                if (!credentials.isEmpty()) {
                                    // 创建一个选择对话框让用户选择凭证
                                    RepoCredentialConfig selectedCredential = showCredentialSelectionDialog(credentials, "SVN");
                                    if (selectedCredential != null) {
                                        usernameField.setText(selectedCredential.getUsername());
                                        try {
                                            String decryptedPassword = RSAUtils.decrypt(selectedCredential.getPassword());
                                            passwordField.setText(decryptedPassword);
                                        } catch (Exception e) {
                                            log.error(Messages.log("repo.log.decryptFailed"), e.getMessage(), e);
                                        }
                                    }
                                }
                            } catch (Exception e) {
                                log.error(Messages.log("repo.log.svnCredentialFailed"), e.getMessage(), e);
                            }
                        }
                    }
                }
                ILocalRepositoryReader repositoryReader = EasyRepoReaderFactory.getLocalRepositoryInfoReader(repoType);
                LocalRepoInfo repoInfo = repositoryReader.read(localDir);
                // 如果本地仓库信息中有用户名和密码，则优先使用本地信息
                if (repoInfo.getUsername() != null && !repoInfo.getUsername().isEmpty()) {
                    usernameField.setText(repoInfo.getUsername());
                }
                if (repoInfo.getPassword() != null && !repoInfo.getPassword().isEmpty()) {
                    passwordField.setText(repoInfo.getPassword());
                }
            }
        });

        // 创建按钮行
        HBox buttonBox = new HBox(10);
        Button saveButton = new Button(Messages.get("common.save"));
        saveButton.getStyleClass().add(EasyTheme.BTN_PRIMARY);
        Button cancelButton = new Button(Messages.get("common.cancel"));
        cancelButton.getStyleClass().add(EasyTheme.BTN_SECONDARY);
        buttonBox.getChildren().addAll(cancelButton, saveButton);
        buttonBox.setAlignment(javafx.geometry.Pos.CENTER_RIGHT);
        buttonBox.getStyleClass().add("form-actions");

        // 新增模式：可选“保存后用于当前工作区”，显式动作才切换工作区
        CheckBox useForWorkspaceCheck = new CheckBox(Messages.get("repo.form.useForWorkspace"));
        Label useForWorkspaceHint = new Label(Messages.get("repo.form.useForWorkspaceNote"));
        useForWorkspaceHint.getStyleClass().add("field-hint");
        useForWorkspaceHint.setWrapText(true);
        dialogLayout.getChildren().add(gridPane);
        if (repo == null) {
            dialogLayout.getChildren().addAll(useForWorkspaceCheck, useForWorkspaceHint);
        }

        saveButton.disableProperty().bind(localDirField.textProperty().isEmpty().or(repoNameField.textProperty().isEmpty()));
        cancelButton.setCancelButton(true);
        Label titleLabel = new Label(dialogStage.getTitle());
        titleLabel.getStyleClass().add("section-header");
        javafx.scene.layout.Region headerSpacer = new javafx.scene.layout.Region();
        javafx.scene.layout.HBox.setHgrow(headerSpacer, javafx.scene.layout.Priority.ALWAYS);
        Button closeButton = new Button();
        closeButton.setGraphic(com.easy.deploy.ui.component.common.EasyIcons.close());

        closeButton.getStyleClass().add("window-button");
        closeButton.setOnAction(event -> dialogStage.close());
        HBox header = new HBox(10, titleLabel, headerSpacer, closeButton);
        header.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        header.getStyleClass().add("dialog-header");
        ScrollPane scrollPane = new ScrollPane(dialogLayout);
        scrollPane.setFitToWidth(true);
        scrollPane.getStyleClass().add("details-scroll");
        javafx.scene.layout.BorderPane root = new javafx.scene.layout.BorderPane();
        root.getStyleClass().add("dialog-root");
        root.setTop(header);
        root.setCenter(scrollPane);
        root.setBottom(buttonBox);
        int baseHeight = repo == null ? 340 : 270;
        int credentialHeight = 88;
        com.easy.deploy.ui.component.common.WindowChrome.install(dialogStage, root, header, 720,
                baseHeight + (usernameField.isManaged() ? credentialHeight : 0));
        usernameField.managedProperty().addListener((obs, previous, visible) ->
                dialogStage.setHeight(dialogStage.getHeight() + (visible ? credentialHeight : -credentialHeight)));
        if (repo == null) dialogStage.setOnShown(event -> selectDirButton.requestFocus());

        // 保存按钮事件
        saveButton.setOnAction(event -> {
            String repoName = repoNameField.getText().trim();
            String localDir = localDirField.getText();
            String repoType = repoTypeText.getText();
            String username = usernameField.getText();
            String password = passwordField.getText();

            // 验证仓库名称是否为空
            if (repoName.isEmpty()) {
                EasyRepoSettingMenu.showAlert(Alert.AlertType.ERROR, Messages.get("common.error"), Messages.get("repo.validate.nameRequired"));
                return;
            }

            // 验证本地目录是否为空
            if (localDirField.getText().isEmpty()) {
                EasyRepoSettingMenu.showAlert(Alert.AlertType.ERROR, Messages.get("common.error"), Messages.get("repo.validate.localDirRequired"));
                return;
            }

            // 创建或更新仓库配置
            MultiRepositoryConfig newRepo;
            if (repo == null) {
                // 检查新增的仓库名称是否已存在
                Map<String, MultiRepositoryConfig> repoConfigMap = configRegistry.getRepoConfigMap();
                if (repoConfigMap.containsKey(repoName)) {
                    EasyRepoSettingMenu.showAlert(Alert.AlertType.ERROR, Messages.get("common.error"), Messages.get("repo.validate.nameExists"));
                    return;
                }
                newRepo = new MultiRepositoryConfig();
            } else {
                // 修改模式，检查是否更改了仓库名称以及新名称是否已存在
                Map<String, MultiRepositoryConfig> repoConfigMap = configRegistry.getRepoConfigMap();
                if (!repo.getRepo().equals(repoName) && repoConfigMap.containsKey(repoName)) {
                    EasyRepoSettingMenu.showAlert(Alert.AlertType.ERROR, Messages.get("common.error"), Messages.get("repo.validate.nameExists"));
                    return;
                }
                newRepo = repo;
            }

            newRepo.setRepo(repoName);
            newRepo.setType(repoTypeText.getText());

            RepositoryConfig repositoryConfig = newRepo.getRepositoryConfig();
            if (repositoryConfig == null) {
                repositoryConfig = new RepositoryConfig();
                newRepo.setRepositoryConfig(repositoryConfig);
            }

            repositoryConfig.setLocalRepoRoot(localDirField.getText());
            repositoryConfig.setUsername(usernameField.getText());
            try {
                password = passwordField.getText();
                if (password != null && password.length() > 0) {
                    repositoryConfig.setPassword(RSAUtils.encrypt(password));
                } else if (repo != null && repo.getRepositoryConfig() != null) {
                    // 已保存的凭证：不修改则保留原有密文
                    repositoryConfig.setPassword(repo.getRepositoryConfig().getPassword());
                } else {
                    // 如果密码为空，设置为空字符串
                    repositoryConfig.setPassword("");
                }
            } catch (Exception e) {
                e.printStackTrace();
            }

            try {
                log.info(Messages.log("repo.log.saving"),
                         newRepo.getRepo(), newRepo.getType(),
                         newRepo.getRepositoryConfig() != null ? newRepo.getRepositoryConfig().getLocalRepoRoot() : null);

                // 保存到数据库：保存与切换工作区解耦，只有显式切换动作才改变当前仓库
                log.info(Messages.log("repo.log.saveCall"));
                multiRepoManager.saveOrUpdate(newRepo);

                // 刷新 IDEA 项目配置
                if (easyIdeaProjectConfigManager != null) {
                    easyIdeaProjectConfigManager.refresh();
                }

                log.info(Messages.log("repo.log.saved"));

                // 刷新配置映射
                Map<String, MultiRepositoryConfig> repoConfigMap = configRegistry.getRepoConfigMap();
                if (repo == null) {
                    // 新增仓库
                    repoConfigMap.put(newRepo.getRepo(), newRepo);
                    log.info(Messages.log("repo.log.mapAdded"), newRepo.getRepo());
                } else {
                    // 修改仓库 - 如果仓库名称发生变化，需要更新映射
                    if (!repo.getRepo().equals(newRepo.getRepo())) {
                        repoConfigMap.remove(repo.getRepo());
                        log.info(Messages.log("repo.log.mapRemovedOld"), repo.getRepo());
                    }
                    repoConfigMap.put(newRepo.getRepo(), newRepo);
                    log.info(Messages.log("repo.log.mapUpdated"), newRepo.getRepo());
                }

                // 刷新列表
                refreshCallback.run();

                dialogStage.close();
                if (useForWorkspaceCheck.isSelected()) {
                    // 显式动作：保存后用于当前工作区
                    useForWorkspaceCallback.accept(newRepo);
                } else {
                    // 保存成功使用非阻断 Toast 反馈
                    com.easy.deploy.ui.component.common.EasyToast.success(parentStage, Messages.get("repo.save.success"));
                }
            } catch (SQLException e) {
                log.error(Messages.log("repo.log.saveFailed"), e.getMessage(), e);
                EasyRepoSettingMenu.showAlert(Alert.AlertType.ERROR, Messages.get("common.error"), Messages.get("repo.save.failed", e.getMessage()));
            }
        });

        // 取消按钮事件
        cancelButton.setOnAction(event -> dialogStage.close());

        dialogStage.showAndWait();
    }

    /**
     * 隐藏控件
     */
    private void hideControls(Control... controls) {
        for (Control control : controls) {
            control.setVisible(false);
            control.setManaged(false);
        }
    }

    /**
     * 显示控件
     */
    private void showControls(Control... controls) {
        for (Control control : controls) {
            control.setVisible(true);
            control.setManaged(true);
        }
    }

    /**
     * 显示凭证选择对话框
     */
    private RepoCredentialConfig showCredentialSelectionDialog(List<RepoCredentialConfig> credentials, String repoTypeName) {
        if (credentials.isEmpty()) {
            return null;
        }

        Stage dialogStage = new Stage();
        dialogStage.setTitle(Messages.get("repo.credentialSelect.title", repoTypeName));
        dialogStage.initModality(Modality.WINDOW_MODAL);
        // 使用当前线程的窗口作为所有者
        Window ownerWindow = javafx.stage.Window.getWindows().stream()
            .filter(Window::isFocused)
            .findFirst()
            .orElse(null);
        if (ownerWindow != null) {
            dialogStage.initOwner(ownerWindow);
        }

        VBox dialogLayout = new VBox(10);
        dialogLayout.setPadding(new Insets(20));

        Label label = new Label(Messages.get("repo.credentialSelect.label", repoTypeName));
        ListView<RepoCredentialConfig> listView = new ListView<>();
        listView.getItems().addAll(credentials);

        // 设置单元格工厂以显示有意义的信息
        listView.setCellFactory(lv -> new javafx.scene.control.ListCell<RepoCredentialConfig>() {
            @Override
            protected void updateItem(RepoCredentialConfig item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                } else {
                    String description = item.getDescription();
                    if (description == null || description.trim().isEmpty()) {
                        description = item.getUsername();
                    } else {
                        description = item.getUsername() + " (" + description + ")";
                    }
                    setText(description);
                }
            }
        });

        HBox buttonBox = new HBox(10);
        Button selectButton = new Button(Messages.get("repo.credentialSelect.select"));
        Button cancelButton = new Button(Messages.get("common.cancel"));
        buttonBox.getChildren().addAll(selectButton, cancelButton);

        dialogLayout.getChildren().addAll(label, listView, buttonBox);

        com.easy.deploy.ui.component.common.WindowChrome.installWithHeader(dialogStage, dialogLayout, 400, 300);

        // 默认选择第一个项目
        if (!credentials.isEmpty()) {
            listView.getSelectionModel().select(0);
        }

        // 选择按钮事件
        selectButton.setOnAction(event -> {
            dialogStage.close();
        });

        // 取消按钮事件
        cancelButton.setOnAction(event -> {
            listView.getSelectionModel().clearSelection();
            dialogStage.close();
        });

        // 双击选择
        listView.setOnMouseClicked(event -> {
            if (event.getClickCount() == 2) {
                dialogStage.close();
            }
        });

        dialogStage.showAndWait();

        return listView.getSelectionModel().getSelectedItem();
    }
}
