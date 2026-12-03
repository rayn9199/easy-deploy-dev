package com.easy.deploy.ui.component.menu.repo;

import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.core.reader.beans.config.MultiRepositoryConfig;
import com.easy.deploy.core.reader.beans.config.RepoCredentialConfig;
import com.easy.deploy.core.reader.beans.config.RepositoryConfig;
import com.easy.deploy.core.reader.constant.EasyRepoConstant;
import com.easy.deploy.core.reader.factory.EasyRepoReaderFactory;
import com.easy.deploy.core.reader.manager.MultiRepoManager;
import com.easy.deploy.core.reader.manager.db.DBManager;
import com.easy.deploy.core.reader.manager.db.RepoCredentialDAO;
import com.easy.deploy.core.reader.manager.idea.EasyIdeaProjectConfigManager;
import com.easy.deploy.core.reader.registry.ConfigRegistry;
import com.easy.deploy.core.reader.security.RSAUtils;
import com.easy.deploy.core.reader.util.EasyRepoUtils;
import org.springframework.beans.factory.annotation.Autowired;
import com.easy.deploy.core.repo.ILocalRepositoryReader;
import com.easy.deploy.core.repo.bean.LocalRepoInfo;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.DirectoryChooser;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.application.Platform;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.easy.deploy.ui.event.EasyRepoChangedEvent;
import com.easy.deploy.ui.event.EasyRepoChangedListener;

import java.io.File;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.stage.Window;

public class EasyRepoSettingMenu {
    private static final Logger log = LoggerFactory.getLogger(EasyRepoSettingMenu.class);
    private final Stage ownerStage;

    private final List<EasyRepoChangedListener> listeners = new ArrayList<>();
    private TableView<MultiRepositoryConfig> tableView;
    private ObservableList<MultiRepositoryConfig> repoList;
    private final RepoCredentialDAO repoCredentialDAO;
    private final ConfigRegistry configRegistry;
    private final MultiRepoManager multiRepoManager;
    private final EasyIdeaProjectConfigManager easyIdeaProjectConfigManager;

    public EasyRepoSettingMenu(Stage ownerStage, RepoCredentialDAO repoCredentialDAO, ConfigRegistry configRegistry, MultiRepoManager multiRepoManager, EasyIdeaProjectConfigManager easyIdeaProjectConfigManager) {
        this.ownerStage = ownerStage;
        this.repoCredentialDAO = repoCredentialDAO;
        this.configRegistry = configRegistry;
        this.multiRepoManager = multiRepoManager;
        this.easyIdeaProjectConfigManager = easyIdeaProjectConfigManager;
    }

    public EasyRepoSettingMenu(Stage ownerStage) {
        this.ownerStage = ownerStage;
        RepoCredentialDAO tempDao = null;
        ConfigRegistry tempConfigRegistry = null;
        MultiRepoManager tempMultiRepoManager = null;
        EasyIdeaProjectConfigManager tempEasyIdeaProjectConfigManager = null;
        // 通过Spring Context Util获取实例
        try {
            tempDao = com.easy.deploy.util.SpringContextUtil.getBean(RepoCredentialDAO.class);
            tempConfigRegistry = com.easy.deploy.util.SpringContextUtil.getBean(ConfigRegistry.class);
            tempMultiRepoManager = com.easy.deploy.util.SpringContextUtil.getBean(MultiRepoManager.class);
            tempEasyIdeaProjectConfigManager = com.easy.deploy.util.SpringContextUtil.getBean(EasyIdeaProjectConfigManager.class);
        } catch (Exception e) {
            // 如果无法获取实例，记录错误但不创建实例，稍后处理
            org.slf4j.LoggerFactory.getLogger(EasyRepoSettingMenu.class)
                .error(Messages.log("repo.log.beanUnavailable"), e);
        }
        this.repoCredentialDAO = tempDao;
        this.configRegistry = tempConfigRegistry;
        this.multiRepoManager = tempMultiRepoManager;
        this.easyIdeaProjectConfigManager = tempEasyIdeaProjectConfigManager;
    }

    public void popupSettingMenu() {
        // 创建一个新的窗口（Stage）
        Stage settingsStage = new Stage();

        // 设置窗口的标题
        settingsStage.setTitle(Messages.get("repo.manager.title"));

        // 设置窗口为模态窗口（阻塞主窗口的交互）
        settingsStage.initModality(Modality.WINDOW_MODAL);
        settingsStage.initOwner(ownerStage); // 设置父窗口为主窗口

        // 设置界面的内容
        VBox layout = new VBox(10);
        layout.setPadding(new Insets(20));

        // 创建表格视图显示仓库列表
        tableView = new TableView<>();
        tableView.setPrefHeight(300);
        
        // 创建表格列
        TableColumn<MultiRepositoryConfig, String> repoNameCol = new TableColumn<>(Messages.get("repo.column.name"));
        repoNameCol.setCellValueFactory(cellData -> new javafx.beans.property.SimpleStringProperty(cellData.getValue().getRepo()));
        
        TableColumn<MultiRepositoryConfig, String> repoTypeCol = new TableColumn<>(Messages.get("repo.column.type"));
        repoTypeCol.setCellValueFactory(cellData -> new javafx.beans.property.SimpleStringProperty(cellData.getValue().getType()));
        
        TableColumn<MultiRepositoryConfig, String> localDirCol = new TableColumn<>(Messages.get("repo.column.localDir"));
        localDirCol.setCellValueFactory(cellData -> {
            RepositoryConfig repoConfig = cellData.getValue().getRepositoryConfig();
            return new javafx.beans.property.SimpleStringProperty(repoConfig != null ? repoConfig.getLocalRepoRoot() : "");
        });
        
        tableView.getColumns().addAll(repoNameCol, repoTypeCol, localDirCol);

        // 加载仓库数据
        loadRepoData();

        // 创建按钮面板
        HBox buttonBox = new HBox(10);
        Button addButton = new Button(Messages.get("repo.button.add"));
        Button editButton = new Button(Messages.get("repo.button.edit"));
        Button deleteButton = new Button(Messages.get("repo.button.delete"));
        Button switchButton = new Button(Messages.get("repo.button.switch"));
        Button exportButton = new Button(Messages.get("common.export"));
        Button importButton = new Button(Messages.get("common.import"));
        Button closeButton = new Button(Messages.get("common.close"));

        // 导出配置事件
        exportButton.setOnAction(event -> exportRepos());
        // 导入配置事件
        importButton.setOnAction(event -> importRepos());

        buttonBox.getChildren().addAll(addButton, editButton, deleteButton, switchButton, exportButton, importButton, closeButton);

        // 添加组件到布局
        layout.getChildren().addAll(new Label(Messages.get("repo.list.label")), tableView, buttonBox);

        // 新增仓库事件
        addButton.setOnAction(event -> showRepoEditDialog(null, settingsStage));

        // 修改仓库事件
        editButton.setOnAction(event -> {
            MultiRepositoryConfig selectedRepo = tableView.getSelectionModel().getSelectedItem();
            if (selectedRepo != null) {
                showRepoEditDialog(selectedRepo, settingsStage);
            } else {
                showAlert(Alert.AlertType.WARNING, Messages.get("common.warning"), Messages.get("repo.warn.selectToEdit"));
            }
        });

        // 删除仓库事件
        deleteButton.setOnAction(event -> {
            MultiRepositoryConfig selectedRepo = tableView.getSelectionModel().getSelectedItem();
            if (selectedRepo != null) {
                Alert confirmAlert = new Alert(Alert.AlertType.CONFIRMATION);
                confirmAlert.setTitle(Messages.get("repo.delete.confirmTitle"));
                confirmAlert.setHeaderText(null);
                confirmAlert.setContentText(Messages.get("repo.delete.confirmText", selectedRepo.getRepo()));

                Optional<ButtonType> result = confirmAlert.showAndWait();
                if (result.isPresent() && result.get() == ButtonType.OK) {
                    try {
                        // 从数据库中删除仓库记录
                        String deleteSql = "DELETE FROM easy_repo WHERE repo = ?";
                        String actualDeleteSql = deleteSql.replace("?", "'" + selectedRepo.getRepo() + "'");
                        log.info(Messages.log("repo.log.deleteSql"), actualDeleteSql);
                        DBManager dbManager = com.easy.deploy.util.SpringContextUtil.getBean(DBManager.class); // 从Spring容器获取DBManager实例
                        int rowsAffected = dbManager.updateWithParams(deleteSql, selectedRepo.getRepo());
                        log.info(Messages.log("repo.log.deleteRows"), rowsAffected);

                        // 从配置映射中移除
                        Map<String, MultiRepositoryConfig> repoConfigMap = configRegistry.getRepoConfigMap();
                        repoConfigMap.remove(selectedRepo.getRepo());

                        // 如果删除的是当前仓库，则清空当前仓库
                        if (multiRepoManager.getCurrentRepo() != null &&
                            multiRepoManager.getCurrentRepo().getRepo().equals(selectedRepo.getRepo())) {
                            multiRepoManager.setCurrentRepo(null);
                        }

                        // 刷新列表
                        loadRepoData();
//                        fireEasyRepoChangedEvent(null);
                        showAlert(Alert.AlertType.INFORMATION, Messages.get("common.success"), Messages.get("repo.delete.success"));
                    } catch (Exception e) {
                        log.error(Messages.log("repo.log.deleteFailed"), e.getMessage(), e);
                        showAlert(Alert.AlertType.ERROR, Messages.get("common.error"), Messages.get("repo.delete.failed", e.getMessage()));
                    }
                }
            } else {
                showAlert(Alert.AlertType.WARNING, Messages.get("common.warning"), Messages.get("repo.warn.selectToDelete"));
            }
        });

        // 切换到选中仓库事件
        switchButton.setOnAction(event -> {
            MultiRepositoryConfig selectedRepo = tableView.getSelectionModel().getSelectedItem();
            if (selectedRepo != null) {
                try {
                    log.info(Messages.log("repo.log.switching"), selectedRepo.getRepo());
                    log.info(Messages.log("repo.log.switchCall"), selectedRepo.getRepo());
                    multiRepoManager.switchTo(selectedRepo);
                    log.info(Messages.log("repo.log.switched"), selectedRepo.getRepo());

                    // 刷新 IDEA 项目配置
                    if (easyIdeaProjectConfigManager != null) {
                        easyIdeaProjectConfigManager.refresh();
                        log.info(Messages.log("repo.log.ideaRefreshed"));
                    }

                    // 更新配置映射
                    Map<String, MultiRepositoryConfig> repoConfigMap = configRegistry.getRepoConfigMap();
                    repoConfigMap.put(selectedRepo.getRepo(), selectedRepo);
                    log.info(Messages.log("repo.log.mapUpdated"), selectedRepo.getRepo());

                    fireEasyRepoChangedEvent(selectedRepo);
                    showAlert(Alert.AlertType.INFORMATION, Messages.get("common.success"), Messages.get("repo.switch.success", selectedRepo.getRepo()));
                } catch (SQLException e) {
                    log.error(Messages.log("repo.log.switchFailed"), e.getMessage(), e);
                    showAlert(Alert.AlertType.ERROR, Messages.get("common.error"), Messages.get("repo.switch.failed", e.getMessage()));
                }
            } else {
                showAlert(Alert.AlertType.WARNING, Messages.get("common.warning"), Messages.get("repo.warn.selectToSwitch"));
            }
        });

        // 关闭按钮事件
        closeButton.setOnAction(event -> settingsStage.close());

        // 双击行事件 - 编辑选中的仓库
        tableView.setRowFactory(tv -> {
            TableRow<MultiRepositoryConfig> row = new TableRow<>();
            row.setOnMouseClicked(event -> {
                if (event.getClickCount() == 2 && (!row.isEmpty())) {
                    MultiRepositoryConfig rowData = row.getItem();
                    showRepoEditDialog(rowData, settingsStage);
                }
            });
            return row;
        });

        // 创建场景和设置到窗口
        Scene scene = new Scene(layout, 800, 500);

        settingsStage.setScene(scene);

        // 显示设置窗口
        settingsStage.show();
    }

    /**
     * 加载仓库数据到表格
     */
    private void loadRepoData() {
        Map<String, MultiRepositoryConfig> repoConfigMap = configRegistry.getRepoConfigMap();
        repoList = FXCollections.observableArrayList(repoConfigMap.values());
        tableView.setItems(repoList);
    }

    /**
     * 显示仓库编辑对话框
     */
    private void showRepoEditDialog(MultiRepositoryConfig repo, Stage parentStage) {
        Stage dialogStage = new Stage();
        dialogStage.setTitle(repo == null ? Messages.get("repo.dialog.addTitle") : Messages.get("repo.dialog.editTitle"));
        dialogStage.initModality(Modality.WINDOW_MODAL);
        dialogStage.initOwner(parentStage);

        // 创建对话框界面
        VBox dialogLayout = new VBox(10);
        dialogLayout.setPadding(new Insets(20));

        GridPane gridPane = new GridPane();
        gridPane.setHgap(10);
        gridPane.setVgap(10);

        // 仓库名称
        Label repoNameLabel = new Label(Messages.get("repo.form.name"));
        TextField repoNameField = new TextField();
        repoNameField.setPromptText(Messages.get("repo.form.namePrompt"));
        if (repo != null) {
            repoNameField.setText(repo.getRepo());
        }
        gridPane.add(repoNameLabel, 0, 0);
        gridPane.add(repoNameField, 1, 0);

        // 本地仓库目录
        Label localDirLabel = new Label(Messages.get("repo.form.localDir"));
        TextField localDirField = new TextField();
        localDirField.setEditable(false); // 设置为不可手动编辑
        Button selectDirButton = new Button(Messages.get("repo.form.selectDir"));
        gridPane.add(localDirLabel, 0, 1);
        gridPane.add(localDirField, 1, 1);
        gridPane.add(selectDirButton, 2, 1);

        // 仓库类型
        Label repoTypeLabel = new Label(Messages.get("repo.form.type"));
        Label repoTypeText = new Label();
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
        passwordFailedLabel.setStyle("-fx-text-fill: #910202");
        passwordField.textProperty().addListener((obs, oldValue, newValue) -> {
            passwordFailedLabel.setText("");
        });
        passwordField.setMinWidth(300);
        gridPane.add(passwordLabel, 0, 4);
        gridPane.add(passwordField, 1, 4);
        gridPane.add(passwordFailedLabel, 2, 4);

        // 如果是修改模式，填充现有数据
        if (repo != null) {
            RepositoryConfig repoConfig = repo.getRepositoryConfig();
            if (repoConfig != null) {
                localDirField.setText(repoConfig.getLocalRepoRoot());
                usernameField.setText(repoConfig.getUsername());
                try {
                    String decryptedPassword = RSAUtils.decrypt(repoConfig.getPassword());
                    if (decryptedPassword != null) {
                        passwordField.setText(decryptedPassword);
                        passwordFailedLabel.setText("");
                    } else {
                        passwordFailedLabel.setText(Messages.get("repo.form.passwordTampered"));
                    }
                } catch (Exception e) {
                    e.printStackTrace();
                }
            }
            repoTypeText.setText(repo.getType());
        }

        // 根据仓库类型显示/隐藏用户名和密码字段
        if (repo != null && EasyRepoConstant.REPO_TYPE_GIT.equals(repo.getType())) {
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
        Button cancelButton = new Button(Messages.get("common.cancel"));
        buttonBox.getChildren().addAll(saveButton, cancelButton);

        dialogLayout.getChildren().addAll(gridPane, buttonBox);

        Scene dialogScene = new Scene(dialogLayout, 600, 350);
        dialogStage.setScene(dialogScene);

        // 保存按钮事件
        saveButton.setOnAction(event -> {
            String repoName = repoNameField.getText().trim();
            String localDir = localDirField.getText();
            String repoType = repoTypeText.getText();
            String username = usernameField.getText();
            String password = passwordField.getText();

            // 验证仓库名称是否为空
            if (repoName.isEmpty()) {
                showAlert(Alert.AlertType.ERROR, Messages.get("common.error"), Messages.get("repo.validate.nameRequired"));
                return;
            }

            // 验证本地目录是否为空
            if (localDirField.getText().isEmpty()) {
                showAlert(Alert.AlertType.ERROR, Messages.get("common.error"), Messages.get("repo.validate.localDirRequired"));
                return;
            }

            // 创建或更新仓库配置
            MultiRepositoryConfig newRepo;
            if (repo == null) {
                // 检查新增的仓库名称是否已存在
                Map<String, MultiRepositoryConfig> repoConfigMap = configRegistry.getRepoConfigMap();
                if (repoConfigMap.containsKey(repoName)) {
                    showAlert(Alert.AlertType.ERROR, Messages.get("common.error"), Messages.get("repo.validate.nameExists"));
                    return;
                }
                newRepo = new MultiRepositoryConfig();
            } else {
                // 修改模式，检查是否更改了仓库名称以及新名称是否已存在
                Map<String, MultiRepositoryConfig> repoConfigMap = configRegistry.getRepoConfigMap();
                if (!repo.getRepo().equals(repoName) && repoConfigMap.containsKey(repoName)) {
                    showAlert(Alert.AlertType.ERROR, Messages.get("common.error"), Messages.get("repo.validate.nameExists"));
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

                // 保存到数据库
                log.info(Messages.log("repo.log.saveCall"));
                multiRepoManager.switchTo(newRepo);
                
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
                loadRepoData();

                dialogStage.close();
                fireEasyRepoChangedEvent(newRepo);
                showAlert(Alert.AlertType.INFORMATION, Messages.get("common.success"), Messages.get("repo.save.success"));
            } catch (SQLException e) {
                log.error(Messages.log("repo.log.saveFailed"), e.getMessage(), e);
                showAlert(Alert.AlertType.ERROR, Messages.get("common.error"), Messages.get("repo.save.failed", e.getMessage()));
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
        }
    }

    /**
     * 显示控件
     */
    private void showControls(Control... controls) {
        for (Control control : controls) {
            control.setVisible(true);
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

        Scene dialogScene = new Scene(dialogLayout, 400, 300);
        dialogStage.setScene(dialogScene);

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

    /**
     * 导出仓库配置到JSON文件
     */
    private void exportRepos() {
        Map<String, MultiRepositoryConfig> repoConfigMap = configRegistry.getRepoConfigMap();
        if (repoConfigMap.isEmpty()) {
            showAlert(Alert.AlertType.WARNING, Messages.get("repo.export.tipTitle"), Messages.get("repo.export.nothing"));
            return;
        }

        javafx.stage.FileChooser fileChooser = new javafx.stage.FileChooser();
        fileChooser.setTitle(Messages.get("repo.export.chooserTitle"));
        fileChooser.setInitialFileName("repos_export.json");
        fileChooser.getExtensionFilters().add(new javafx.stage.FileChooser.ExtensionFilter(Messages.get("repo.file.json"), "*.json"));

        File file = fileChooser.showSaveDialog(ownerStage);
        if (file != null) {
            try {
                String json = buildExportJson(repoConfigMap);
                try (java.io.BufferedWriter writer = new java.io.BufferedWriter(new java.io.OutputStreamWriter(new java.io.FileOutputStream(file), java.nio.charset.StandardCharsets.UTF_8))) {
                    writer.write(json);
                }
                showAlert(Alert.AlertType.INFORMATION, Messages.get("repo.export.successTitle"), Messages.get("repo.export.success", file.getAbsolutePath()));
            } catch (Exception e) {
                log.error(Messages.log("repo.log.exportFailed"), e);
                showAlert(Alert.AlertType.ERROR, Messages.get("repo.export.failedTitle"), Messages.get("repo.export.failed", e.getMessage()));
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
    private void importRepos() {
        javafx.stage.FileChooser fileChooser = new javafx.stage.FileChooser();
        fileChooser.setTitle(Messages.get("repo.import.chooserTitle"));
        fileChooser.getExtensionFilters().add(new javafx.stage.FileChooser.ExtensionFilter(Messages.get("repo.file.json"), "*.json"));

        File file = fileChooser.showOpenDialog(ownerStage);
        if (file != null) {
            try {
                String json = readFileContent(file);
                ImportData importData = parseImportJson(json);

                if (importData.repos.isEmpty() && importData.credentials.isEmpty()) {
                    showAlert(Alert.AlertType.WARNING, Messages.get("repo.import.tipTitle"), Messages.get("repo.import.nothing"));
                    return;
                }

                // 显示导入预览对话框
                showImportPreviewDialog(importData);

            } catch (Exception e) {
                log.error(Messages.log("repo.log.importFailed"), e);
                showAlert(Alert.AlertType.ERROR, Messages.get("repo.import.failedTitle"), Messages.get("repo.import.failed", e.getMessage()));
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
        confirmButton.setStyle("-fx-background-color: #4CAF50; -fx-text-fill: white;");
        confirmButton.setOnAction(e -> {
            executeImport(importData, skipRepoExisting.isSelected(), skipCredExisting.isSelected());
            previewStage.close();
        });

        Button cancelButton = new Button(Messages.get("common.cancel"));
        cancelButton.setOnAction(e -> previewStage.close());

        buttonBox.getChildren().addAll(confirmButton, cancelButton);

        content.getChildren().addAll(infoLabel, tabPane, optionsBox, buttonBox);

        Scene scene = new Scene(content, 600, 500);
        previewStage.setScene(scene);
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

                // 保存到数据库
                multiRepoManager.switchTo(newRepo);
                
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

        loadRepoData(); // 刷新列表

        String message = Messages.get("repo.import.result", repoImported, repoSkipped, credImported, credSkipped);
        showAlert(Alert.AlertType.INFORMATION, Messages.get("repo.import.resultTitle"), message);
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

    /**
     * 添加事件
     */
    public void addEasyRepoChangedListener(EasyRepoChangedListener listener) {
        this.listeners.add(listener);
    }

    private void fireEasyRepoChangedEvent(MultiRepositoryConfig newRepo) {
        for (EasyRepoChangedListener listener : this.listeners) {
            listener.onEasyRepoChanged(new EasyRepoChangedEvent(newRepo));
        }
    }
}