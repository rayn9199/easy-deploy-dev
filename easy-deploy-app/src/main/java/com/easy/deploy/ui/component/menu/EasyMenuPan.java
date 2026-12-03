package com.easy.deploy.ui.component.menu;

import com.easy.deploy.core.i18n.EasyLanguage;
import com.easy.deploy.core.i18n.LanguageManager;
import com.easy.deploy.core.i18n.Messages;

import com.easy.deploy.core.deploy.bean.EasyBackupTask;
import com.easy.deploy.core.deploy.manager.backup.EasyBackupManager;
import com.easy.deploy.core.reader.beans.config.MultiRepositoryConfig;
import com.easy.deploy.core.reader.constant.EasyRepoConstant;
import com.easy.deploy.core.reader.factory.EasyRepoReaderFactory;
import com.easy.deploy.core.reader.manager.MultiRepoManager;
import com.easy.deploy.core.reader.manager.idea.EasyIdeaGlobalConfigManager;
import com.easy.deploy.core.reader.manager.idea.EasyIdeaProjectConfigManager;
import com.easy.deploy.core.reader.registry.ConfigRegistry;
import com.easy.deploy.core.repo.ILocalRepositoryReader;
import com.easy.deploy.core.repo.bean.LocalRepoInfo;
import org.springframework.beans.factory.annotation.Autowired;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.Stage;
import javafx.util.Callback;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.easy.deploy.ui.component.menu.host.EasyHostSettingMenu;
import com.easy.deploy.ui.component.menu.idea.EasyIdeaSettingMenu;
import com.easy.deploy.ui.component.menu.repo.EasyRepoSettingMenu;
import com.easy.deploy.ui.component.menu.credential.RepoCredentialSettingMenu;
import com.easy.deploy.ui.constant.UIConstant;
import com.easy.deploy.ui.event.EasyMenuClickedEvent;
import com.easy.deploy.ui.event.EasyMenuClickedListener;
import com.easy.deploy.ui.event.EasyRepoChangedEvent;

import java.sql.SQLException;
import java.util.*;
import java.util.stream.Collectors;

public class EasyMenuPan {
    private static final Logger log = LoggerFactory.getLogger(EasyMenuPan.class);

    private final Stage ownerStage;

    private EasyRepoSettingMenu repoSettingMenu;

    private EasyHostSettingMenu hostSettingMenu;

    private EasyIdeaSettingMenu easyIdeaSettingMenu;

    private RepoCredentialSettingMenu repoCredentialSettingMenu;

    private Label repoLabel;

    private ComboBox<LocalRepoInfo> repoNameComboBox;

    private final List<EasyMenuClickedListener> menuListeners = new ArrayList<>();

    private static final String REPO_SETTING_DIVIDER_LINE = "----------------";

    private static final String CHECKBOX_REPO_SETTING = Messages.get("menu.settings.repo");

    private final ConfigRegistry configRegistry;
    private final MultiRepoManager multiRepoManager;

    public EasyMenuPan(Stage ownerStage, ConfigRegistry configRegistry, MultiRepoManager multiRepoManager) {
        this.ownerStage = ownerStage;
        this.configRegistry = configRegistry;
        this.multiRepoManager = multiRepoManager;
        EasyIdeaProjectConfigManager easyIdeaProjectConfigManager = com.easy.deploy.util.SpringContextUtil.getBean(EasyIdeaProjectConfigManager.class);
        if (easyIdeaProjectConfigManager != null) {
            easyIdeaProjectConfigManager.refresh();
        }
    }

    public EasyMenuPan(Stage ownerStage) {
        this.ownerStage = ownerStage;
        ConfigRegistry tempConfigRegistry = null;
        MultiRepoManager tempMultiRepoManager = null;
        try {
            tempConfigRegistry = com.easy.deploy.util.SpringContextUtil.getBean(ConfigRegistry.class);
            tempMultiRepoManager = com.easy.deploy.util.SpringContextUtil.getBean(MultiRepoManager.class);
        } catch (Exception e) {
            log.error(Messages.log("menu.log.beanUnavailable"), e);
        }
        this.configRegistry = tempConfigRegistry;
        this.multiRepoManager = tempMultiRepoManager;
        EasyIdeaProjectConfigManager easyIdeaProjectConfigManager = com.easy.deploy.util.SpringContextUtil.getBean(EasyIdeaProjectConfigManager.class);
        if (easyIdeaProjectConfigManager != null) {
            easyIdeaProjectConfigManager.refresh();
        }
    }

    /**
     * 最小化按钮
     */
    private Button minimizeButton;

    public HBox show() {
        // 创建自定义标题栏
        HBox customTitleBar = new HBox();
        customTitleBar.setPadding(new Insets(2, 10, 0, 5));
        customTitleBar.setSpacing(0);
        customTitleBar.setStyle("-fx-alignment: center-left;");
        if (UIConstant.DEBUG) {
            customTitleBar.setStyle("-fx-border-color: #0bef31");
        }

        // 添加窗口标题
        Label titleLabel = new Label("EasyDeploy");
        titleLabel.setStyle(" -fx-font-size: 12px;-fx-padding: 0 0 0 5");

        // 添加菜单栏
        MenuBar menuBar = new MenuBar();
        menuBar.setStyle("-fx-background-color: transparent;"); // 背景透明，与自定义标题栏融合

        // 刷新菜单
        Menu fileMenu = new Menu(Messages.get("menu.file"));
        MenuItem refreshItem = new MenuItem(Messages.get("common.refresh"));
        refreshItem.setOnAction(e -> {
            fireRefreshEvent();
        });
        fileMenu.getItems().add(refreshItem);

        MenuItem backupItem = new MenuItem(Messages.get("menu.file.backup"));
        backupItem.setOnAction(e -> {
            com.easy.deploy.ui.component.menu.backup.EasyBackupMenu backupMenu =
                new com.easy.deploy.ui.component.menu.backup.EasyBackupMenu(ownerStage);
            backupMenu.popupBackupMenu();
        });
        fileMenu.getItems().add(backupItem);

        // 创建设置菜单
        Menu settingsMenu = new Menu(Messages.get("menu.settings"));
        MenuItem preferencesItem = new MenuItem(Messages.get("menu.settings.repo"));
        MenuItem ideaSettingItem = new MenuItem(Messages.get("menu.settings.idea"));
        MenuItem hostSettingItem = new MenuItem(Messages.get("menu.settings.host"));
        // 通过Spring Context Util获取RepoCredentialDAO实例
        com.easy.deploy.core.reader.manager.db.RepoCredentialDAO repoCredentialDAO = null;
        try {
            repoCredentialDAO = com.easy.deploy.util.SpringContextUtil.getBean(com.easy.deploy.core.reader.manager.db.RepoCredentialDAO.class);
        } catch (Exception e) {
            log.error(Messages.log("menu.log.credentialDaoUnavailable"), e);
            // 不创建默认实例，因为这会导致DBManager未正确注入的问题
        }
        EasyIdeaProjectConfigManager easyIdeaProjectConfigManager = com.easy.deploy.util.SpringContextUtil.getBean(EasyIdeaProjectConfigManager.class);
        this.repoSettingMenu = new EasyRepoSettingMenu(ownerStage, repoCredentialDAO, configRegistry, multiRepoManager, easyIdeaProjectConfigManager);
        this.repoSettingMenu.addEasyRepoChangedListener(event -> {
            Object source = event.getSource();
            if (source instanceof MultiRepositoryConfig) {
                resetRepoList((MultiRepositoryConfig) source);
            }
        });
        this.easyIdeaSettingMenu = new EasyIdeaSettingMenu(ownerStage);

        // 创建仓库密码设置菜单项
        MenuItem credentialSettingItem = new MenuItem(Messages.get("menu.settings.credential"));
        // 分支管理菜单事件
        preferencesItem.setOnAction(e -> popupRepoSettingMenu());
        ideaSettingItem.setOnAction(e -> popupIdeaSettingMenu());
        credentialSettingItem.setOnAction(e -> popupRepoCredentialSettingMenu());
        MenuItem languageItem = new MenuItem(Messages.get("menu.settings.language"));
        languageItem.setOnAction(e -> showLanguageDialog());
        settingsMenu.getItems().addAll(preferencesItem, hostSettingItem, ideaSettingItem, credentialSettingItem, languageItem);

        this.hostSettingMenu = new EasyHostSettingMenu(ownerStage);

        hostSettingItem.setOnAction(e -> popupHostSettingMenu());
//        settingsMenu.getItems().add(hostSettingItem);

        // 创建帮助菜单
        Menu helpMenu = new Menu(Messages.get("menu.help"));
        MenuItem aboutItem = new MenuItem(Messages.get("menu.help.about"));
        aboutItem.setOnAction(e -> showAboutDialog());
        helpMenu.getItems().add(aboutItem);

        // 将所有菜单添加到菜单栏
        menuBar.getMenus().addAll(fileMenu, settingsMenu, helpMenu);

        // 添加最小化、关闭按钮
        this.minimizeButton = new Button("-");
        this.minimizeButton.setMinSize(25, 25);

        Button closeButton = new Button("×");
        closeButton.setMinSize(25, 25);
        closeButton.setOnMouseEntered(event -> {
            closeButton.setStyle("-fx-background-color: #d31717; -fx-font-size: 14px;");
        });
        closeButton.setOnMouseExited(event -> {
            closeButton.setStyle("-fx-background-color: transparent; -fx-font-size: 14px;");
        });
        closeButton.setOnAction(e -> {
            Platform.exit();
            System.exit(0);
        });

        this.minimizeButton.setOnMouseEntered(event -> {
            this.minimizeButton.setStyle("-fx-background-color: lightgray; -fx-font-size: 14px;");
        });
        this.minimizeButton.setOnMouseExited(event -> {
            this.minimizeButton.setStyle("-fx-background-color: transparent; -fx-font-size: 14px;");
        });
        // 设置按钮样式
        this.minimizeButton.setStyle(" -fx-background-color: transparent; -fx-font-size: 14px;");
        closeButton.setStyle("-fx-background-color: transparent; -fx-font-size: 14px;");

        // 标题栏布局
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        repoLabel = new Label();
        repoLabel.setStyle("-fx-padding:0 0 0 10px;-fx-font-size: 12px;-fx-text-fill: gray;");
        MultiRepositoryConfig currentRepo = multiRepoManager.getCurrentRepo();
        if (currentRepo != null) {
            setRepoText(currentRepo.getRepositoryConfig().getLocalRepoRoot());
        }

        // 标题栏切换仓库
        repoNameComboBox = new ComboBox<>();
        repoNameComboBox.setMinWidth(100);
        repoNameComboBox.setEditable(false); // 设置为可编辑，用户也可以输入自定义仓库名称
        repoNameComboBox.setStyle("-fx-background-color: transparent; -fx-text-fill: #242426;-fx-border-style: solid;-fx-border-color: #c4c2c2;-fx-border-width: 1px;-fx-border-radius: 6px;");
        repoNameComboBox.setCellFactory(new Callback<ListView<LocalRepoInfo>, ListCell<LocalRepoInfo>>() {
            @Override
            public ListCell<LocalRepoInfo> call(ListView<LocalRepoInfo> param) {
                return new ListCell<LocalRepoInfo>() {
                    @Override
                    protected void updateItem(LocalRepoInfo localRepo, boolean empty) {
                        super.updateItem(localRepo, empty);
                        String repoName = null;
                        if (localRepo != null) {
                            repoName = localRepo.getRepoName();
                        }
                        if (empty || repoName == null) {
                            setText(null);
                            setGraphic(null);
                        } else {
                            setText(localRepo.getRepoInfo());
                            setId(repoName);
                            setStyle("");  // 恢复默认样式
                            setDisable(false);
                        }
                        if (localRepo != null && localRepo.isEnd()) {  // 如果是分组标题
                            setStyle(getStyle() + ";-fx-border-color: #ddd;-fx-border-width: 0 0 1 0");
                        }
                        setStyle(getStyle() + ";-fx-text-fill: #242426;");
                        if (isSelected()) {
                            setStyle(getStyle() + ";-fx-background-color: transparent");
                            setText("* " + getText());
                        }
                        setOnMouseEntered(event -> {
                            // 鼠标移出后恢复原样
                            if (!isSelected()) {
                                setStyle("-fx-background-color: rgba(208,232,252,0.4);-fx-text-fill: #242426;");
                            } else {
                                setStyle("-fx-background-color: rgb(204,231,254);-fx-border-color:rgb(133,193,245);-fx-text-fill: #242426;");
                            }
                            Object source = event.getSource();
                            log.debug(Messages.log("menu.log.mouseEntered"), source);
                            LocalRepoInfo repo = null;
                            if (source instanceof LocalRepoInfo) {
                                repo = (LocalRepoInfo) source;
                                log.debug(Messages.log("menu.log.repoIsEnd"), repo.isEnd());
                            }
                            if (repo != null && repo.isEnd()) {  // 如果是分组标题
                                setStyle(getStyle() + ";-fx-border-width: 0 0 1 0");
                            }

                        });

                        setOnMouseExited(event -> {
                            if (!isSelected()) {
                                setStyle("-fx-background-color:transparent;-fx-text-fill: #242426;");
                            } else {
                                setStyle("-fx-background-color: rgb(204,231,254);-fx-text-fill: #242426;");
                            }
                            Object source = event.getSource();
                            log.debug(Messages.log("menu.log.mouseExited"), source);
                            LocalRepoInfo repo = null;
                            if (source instanceof LocalRepoInfo) {
                                repo = (LocalRepoInfo) source;
                                log.debug(Messages.log("menu.log.repoIsEnd"), repo.isEnd());
                            }
                            if (repo != null && repo.isEnd()) {  // 如果是分组标题
                                setStyle(getStyle() + ";-fx-border-width: 0 0 1 0");
                            }
                        });


                        //                setOnMouseClicked(event -> {
                        //                    if (isSelected()) {
                        //                        TableView.TableViewSelectionModel<CommitLogFile> selectionModelOnClick = tableView.getSelectionModel();
                        //                        selectionModelOnClick.clearSelection(getIndex());
                        //                    }
                        //                });

                        selectedProperty().addListener((obs, wasSelected, isNowSelected) -> {
                            if (isNowSelected) {
                                setStyle("-fx-background-color: rgb(204,231,254);");
                            } else {
                                setStyle("-fx-background-color:transparent;");
                            }
                        });
                    }
                    @Override
                    protected void layoutChildren() {
                        super.layoutChildren();
                        if (getGraphic() instanceof VBox) {
                            VBox groupContainer = (VBox) getGraphic();
                            for (int i = 0; i < groupContainer.getChildren().size(); i++) {
                                if (groupContainer.getChildren().get(i) instanceof Region) {
                                    Region separator = (Region) groupContainer.getChildren().get(i);
                                    separator.setPrefWidth(getWidth()); // 减去左右内边距
                                }
                            }
                        }
                    }
                };
            }
        });

        repoNameComboBox.setButtonCell(new ListCell<LocalRepoInfo>(){
            @Override
            protected void updateItem(LocalRepoInfo localRepo, boolean empty) {
                super.updateItem(localRepo, empty);
                String localRepoName = null;
                if (localRepo != null) {
                    localRepoName = localRepo.getRepoName();
                }
                if (localRepoName == null) {
                    localRepoName = getId();
                }
                if (localRepoName == null || localRepoName.startsWith("---")) {
                    setText("----------");
                } else if (!CHECKBOX_REPO_SETTING.equals(localRepoName)) {
                    if (localRepo == null) {
                        setText(localRepoName);
                        setId(localRepoName);
                    } else {
                        setText(localRepo.getRepoInfo());
                        setId(localRepo.getRepoName());
                    }

                }
            }
        });

        repoNameComboBox.getSelectionModel().selectedItemProperty().addListener((obs, oldValue, newValue) -> {
            String newRepoName;
            if (newValue == null) {
                return;
            }
            newRepoName = newValue.getRepoName();
            if (oldValue != null) {
                String oldRepoName = oldValue.getRepoName();
                if (newRepoName == null) {
                    newRepoName = oldRepoName;
                }
            }
            if (CHECKBOX_REPO_SETTING.equals(newRepoName) && oldValue != null) {
                popupRepoSettingMenu();
                repoNameComboBox.getSelectionModel().select(oldValue);
            } else if (oldValue == null || (!CHECKBOX_REPO_SETTING.equals(oldValue.getRepoName()) && !Objects.equals(newValue, oldValue))) {
                Map<String, MultiRepositoryConfig> repoConfigMap = configRegistry.getRepoConfigMap();
                MultiRepositoryConfig multiRepositoryConfig = repoConfigMap.get(newRepoName);
                changeRepo(multiRepositoryConfig);
            }
        });
        resetRepoList(currentRepo);
        customTitleBar.getChildren().addAll(titleLabel, menuBar, repoNameComboBox, repoLabel, spacer, this.minimizeButton, closeButton);
        return customTitleBar;
    }

    /**
     * 语言设置：跟随系统 / 简体中文 / English，保存到 setting.db，重启后生效
     */
    private void showLanguageDialog() {
        LanguageManager languageManager;
        try {
            languageManager = com.easy.deploy.util.SpringContextUtil.getBean(LanguageManager.class);
        } catch (Exception e) {
            log.error(Messages.log("menu.log.languageManagerUnavailable"), e);
            showErrorAlert(Messages.get("menu.language.loadFailed", e.getMessage()));
            return;
        }
        EasyLanguage saved = languageManager.getSavedLanguage();

        Stage dialog = new Stage();
        dialog.setTitle(Messages.get("menu.language.title"));
        dialog.initModality(javafx.stage.Modality.WINDOW_MODAL);
        dialog.initOwner(ownerStage);

        ToggleGroup group = new ToggleGroup();
        RadioButton systemButton = new RadioButton(Messages.get("menu.language.system"));
        systemButton.setUserData(EasyLanguage.SYSTEM);
        // 语言名称始终用该语言本身书写，不翻译
        RadioButton zhButton = new RadioButton("简体中文"); // i18n-ignore
        zhButton.setUserData(EasyLanguage.ZH);
        RadioButton enButton = new RadioButton("English");
        enButton.setUserData(EasyLanguage.EN);
        for (RadioButton button : List.of(systemButton, zhButton, enButton)) {
            button.setToggleGroup(group);
            if (button.getUserData() == saved) {
                button.setSelected(true);
            }
        }

        Label hint = new Label(Messages.get("menu.language.restartHint"));
        hint.setWrapText(true);
        hint.setStyle("-fx-text-fill: #666666;");

        Button saveButton = new Button(Messages.get("common.save"));
        saveButton.setDefaultButton(true);
        Button cancelButton = new Button(Messages.get("common.cancel"));
        cancelButton.setCancelButton(true);
        cancelButton.setOnAction(e -> dialog.close());
        saveButton.setOnAction(e -> {
            EasyLanguage selected = group.getSelectedToggle() == null
                    ? EasyLanguage.SYSTEM : (EasyLanguage) group.getSelectedToggle().getUserData();
            dialog.close();
            if (selected == saved) {
                return;
            }
            try {
                languageManager.saveLanguage(selected);
            } catch (Exception ex) {
                log.error(Messages.log("menu.log.languageSaveFailed"), selected, ex);
                showErrorAlert(Messages.get("menu.language.saveFailed", ex.getMessage()));
                return;
            }
            Alert alert = new Alert(Alert.AlertType.INFORMATION);
            alert.initOwner(ownerStage);
            alert.setTitle(Messages.get("menu.settings.language"));
            alert.setHeaderText(null);
            alert.setContentText(Messages.get("menu.language.saved"));
            alert.showAndWait();
        });

        HBox buttons = new HBox(10, saveButton, cancelButton);
        VBox root = new VBox(12, systemButton, zhButton, enButton, hint, buttons);
        root.setPadding(new Insets(20));
        dialog.setScene(new javafx.scene.Scene(root, 360, 220));
        dialog.showAndWait();
    }

    private void showAboutDialog() {
        Alert aboutAlert = new Alert(Alert.AlertType.INFORMATION);
        aboutAlert.setTitle(Messages.get("menu.help.about"));
        aboutAlert.setHeaderText(null);
        aboutAlert.setContentText("EasyDeploy v1.0\nDeveloper: Rayn");
        aboutAlert.showAndWait();
    }

    public Button getMinimizeButton() {
        return minimizeButton;
    }

    public EasyRepoSettingMenu getRepoSettingMenu() {
        return this.repoSettingMenu;
    }

    public void setRepoText(String text) {
        // 添加窗口标题
        repoLabel.setText(text);
    }

    public void addListener(EasyMenuClickedListener listener) {
        this.menuListeners.add(listener);
    }

    private void fireRefreshEvent() {
        for (EasyMenuClickedListener listener : this.menuListeners) {
            listener.onRefresh(new EasyMenuClickedEvent(""));
        }
    }

    private void fireRepoChangedEvent(MultiRepositoryConfig currentRepo) {
        for (EasyMenuClickedListener listener : this.menuListeners) {
            listener.onEasyRepoChanged(new EasyRepoChangedEvent(currentRepo));
        }
    }

    /**
     * 切换仓库
     */
    private void resetRepoList(MultiRepositoryConfig currentRepo) {
        Map<String, MultiRepositoryConfig> repoConfigMap = configRegistry.getRepoConfigMap();
        Collection<MultiRepositoryConfig> multiRepositoryConfigs = repoConfigMap.values();

        LocalRepoInfo[] gitArr = multiRepositoryConfigs.stream().filter(
                config -> EasyRepoConstant.REPO_TYPE_GIT.equals(config.getType())
        ).map(config -> {
            String type = config.getType();
            String path = config.getRepositoryConfig().getLocalRepoRoot();
            return getLocalRepoInfo(type, path);
        }).filter(config -> config.getRepoName() != null).toArray(LocalRepoInfo[]::new);
        LocalRepoInfo[] svnArr = multiRepositoryConfigs.stream().filter(
                config -> EasyRepoConstant.REPO_TYPE_SVN.equals(config.getType())
        ).map(config -> {
            String type = config.getType();
            String path = config.getRepositoryConfig().getLocalRepoRoot();
            return getLocalRepoInfo(type, path);
        }).filter(config -> config.getRepoName() != null).toArray(LocalRepoInfo[]::new);
//        repoNameComboBox.getItems().setAll();
        boolean gitExists = false;
        if (gitArr.length > 0) {
            gitArr[gitArr.length - 1].setEnd(true);
//            repoNameComboBox.getItems().setAll(new LocalRepoInfo("------ Git仓库 ------"));
            repoNameComboBox.getItems().setAll(gitArr); // 添加Git仓库
            gitExists = true;
        }
        if (svnArr.length > 0) {
            svnArr[svnArr.length - 1].setEnd(true);
            if (gitExists) {
                repoNameComboBox.getItems().addAll(svnArr); // 添加Git仓库
            } else {
                repoNameComboBox.getItems().setAll(svnArr); // 添加Git仓库
            }

        }

//        repoNameComboBox.getItems().add(new LocalRepoInfo(REPO_SETTING_DIVIDER_LINE));
        repoNameComboBox.getItems().add(new LocalRepoInfo(CHECKBOX_REPO_SETTING));
        if (currentRepo != null) {
            repoNameComboBox.setValue(new LocalRepoInfo(currentRepo.getRepo()));
            setRepoText(currentRepo.getRepositoryConfig().getLocalRepoRoot());
        }
    }

    private LocalRepoInfo getLocalRepoInfo(String type, String path) {
        ILocalRepositoryReader localRepositoryInfoReader = EasyRepoReaderFactory.getLocalRepositoryInfoReader(type);
        return localRepositoryInfoReader.read(path);
    }

    private void changeRepo(MultiRepositoryConfig anotherRepo) {
        if (anotherRepo != null) {
            repoNameComboBox.setValue(new LocalRepoInfo(anotherRepo.getRepo()));
            setRepoText(anotherRepo.getRepositoryConfig().getLocalRepoRoot());
            try {
                multiRepoManager.switchTo(anotherRepo);
                
                // 刷新 IDEA 项目配置
                EasyIdeaProjectConfigManager easyIdeaProjectConfigManager = com.easy.deploy.util.SpringContextUtil.getBean(EasyIdeaProjectConfigManager.class);
                if (easyIdeaProjectConfigManager != null) {
                    easyIdeaProjectConfigManager.refresh();
                }
            } catch (SQLException e) {
                throw new RuntimeException(Messages.get("menu.repoSwitchFailed"));
            }
            fireRepoChangedEvent(anotherRepo);
        }

    }

    /**
     * 通过菜单弹出仓库设置界面
     */
    public void popupRepoSettingMenu() {
        this.repoSettingMenu.popupSettingMenu();
    }

    /**
     * idea设置
     */
    public void popupIdeaSettingMenu() {
        this.easyIdeaSettingMenu.popupSettingMenu();
    }

    /**
     * 服务器设置
     */
    public void popupHostSettingMenu() {
        this.hostSettingMenu.popupSettingMenu();
    }

    /**
     * 仓库密码设置
     */
    public void popupRepoCredentialSettingMenu() {
        try {
            // 通过Spring Context Util获取RepoCredentialDAO实例
            com.easy.deploy.core.reader.manager.db.RepoCredentialDAO dao =
                com.easy.deploy.util.SpringContextUtil.getBean(com.easy.deploy.core.reader.manager.db.RepoCredentialDAO.class);
            this.repoCredentialSettingMenu = new RepoCredentialSettingMenu(ownerStage, dao);

            if (this.repoCredentialSettingMenu != null) {
                this.repoCredentialSettingMenu.popupSettingMenu();
            } else {
                log.error(Messages.log("menu.log.credentialDialogFailed"));
                showErrorAlert(Messages.get("menu.credentialDialogFailed"));
            }
        } catch (Exception e) {
            log.error(Messages.log("menu.log.credentialDaoFailed"), e);
            showErrorAlert(Messages.get("menu.credentialServiceFailed", e.getMessage()));
        }
    }

    /**
     * 显示错误信息
     */
    private void showErrorAlert(String message) {
        javafx.scene.control.Alert alert = new javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.ERROR);
        alert.setTitle(Messages.get("common.error"));
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }

}
