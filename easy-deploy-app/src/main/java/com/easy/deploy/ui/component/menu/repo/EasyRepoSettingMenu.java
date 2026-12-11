package com.easy.deploy.ui.component.menu.repo;

import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.core.reader.beans.config.MultiRepositoryConfig;
import com.easy.deploy.core.reader.manager.MultiRepoManager;
import com.easy.deploy.core.reader.manager.db.DBManager;
import com.easy.deploy.core.reader.manager.db.RepoCredentialDAO;
import com.easy.deploy.core.reader.manager.idea.EasyIdeaProjectConfigManager;
import com.easy.deploy.core.reader.registry.ConfigRegistry;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.easy.deploy.ui.event.EasyRepoChangedEvent;
import com.easy.deploy.ui.event.EasyRepoChangedListener;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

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

    private RepoEditDialog repoEditDialog;
    private RepoImportExport repoImportExport;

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

        this.repoEditDialog = new RepoEditDialog(repoCredentialDAO, configRegistry, multiRepoManager,
                easyIdeaProjectConfigManager, this::loadRepoData, this::fireEasyRepoChangedEvent);
        this.repoImportExport = new RepoImportExport(ownerStage, configRegistry, multiRepoManager,
                easyIdeaProjectConfigManager, this::loadRepoData);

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
            com.easy.deploy.core.reader.beans.config.RepositoryConfig repoConfig = cellData.getValue().getRepositoryConfig();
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
        exportButton.setOnAction(event -> repoImportExport.exportRepos());
        // 导入配置事件
        importButton.setOnAction(event -> repoImportExport.importRepos());

        buttonBox.getChildren().addAll(addButton, editButton, deleteButton, switchButton, exportButton, importButton, closeButton);

        // 添加组件到布局
        layout.getChildren().addAll(new Label(Messages.get("repo.list.label")), tableView, buttonBox);

        // 新增仓库事件
        addButton.setOnAction(event -> repoEditDialog.show(null, settingsStage));

        // 修改仓库事件
        editButton.setOnAction(event -> {
            MultiRepositoryConfig selectedRepo = tableView.getSelectionModel().getSelectedItem();
            if (selectedRepo != null) {
                repoEditDialog.show(selectedRepo, settingsStage);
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
                    repoEditDialog.show(rowData, settingsStage);
                }
            });
            return row;
        });

        // 创建场景和设置到窗口
        Scene scene = new Scene(layout, 800, 500);
        com.easy.deploy.ui.component.common.UiStyles.apply(scene);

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
     * 显示提示信息
     */
    static void showAlert(Alert.AlertType alertType, String title, String message) {
        Alert alert = new Alert(alertType);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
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
