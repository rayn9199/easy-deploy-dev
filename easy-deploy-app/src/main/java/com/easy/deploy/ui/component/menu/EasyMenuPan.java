package com.easy.deploy.ui.component.menu;

import com.easy.deploy.core.i18n.EasyLanguage;
import com.easy.deploy.core.i18n.LanguageManager;
import com.easy.deploy.core.i18n.Messages;

import com.easy.deploy.core.deploy.bean.EasyBackupTask;
import com.easy.deploy.core.deploy.manager.backup.EasyBackupManager;
import com.easy.deploy.core.reader.beans.config.MultiRepositoryConfig;
import com.easy.deploy.core.reader.manager.MultiRepoManager;
import com.easy.deploy.core.reader.manager.idea.EasyIdeaGlobalConfigManager;
import com.easy.deploy.core.reader.manager.idea.EasyIdeaProjectConfigManager;
import com.easy.deploy.core.reader.registry.ConfigRegistry;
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
import com.easy.deploy.ui.main.MainFrame;
import com.easy.deploy.ui.mcp.DesktopMcpService;
import com.easy.deploy.ui.mcp.McpDialog;
import com.easy.deploy.util.SpringContextUtil;
import com.easy.deploy.ui.component.common.EasyIcons;

import java.util.*;
import java.util.stream.Collectors;

public class EasyMenuPan {
    private static final Logger log = LoggerFactory.getLogger(EasyMenuPan.class);

    private final Stage ownerStage;

    private EasyRepoSettingMenu repoSettingMenu;

    private EasyHostSettingMenu hostSettingMenu;

    private EasyIdeaSettingMenu easyIdeaSettingMenu;

    private RepoCredentialSettingMenu repoCredentialSettingMenu;

    private RepoSwitcher repoSwitcher;

    private final List<EasyMenuClickedListener> menuListeners = new ArrayList<>();
    private final Runnable languageChangedAction;

    private final ConfigRegistry configRegistry;
    private final MultiRepoManager multiRepoManager;

    public EasyMenuPan(Stage ownerStage, ConfigRegistry configRegistry, MultiRepoManager multiRepoManager) {
        this.ownerStage = ownerStage;
        this.languageChangedAction = () -> { };
        this.configRegistry = configRegistry;
        this.multiRepoManager = multiRepoManager;
        EasyIdeaProjectConfigManager easyIdeaProjectConfigManager = com.easy.deploy.util.SpringContextUtil.getBean(EasyIdeaProjectConfigManager.class);
        if (easyIdeaProjectConfigManager != null) {
            easyIdeaProjectConfigManager.refresh();
        }
    }

    public EasyMenuPan(Stage ownerStage) {
        this(ownerStage, () -> { });
    }

    public EasyMenuPan(Stage ownerStage, Runnable languageChangedAction) {
        this.ownerStage = ownerStage;
        this.languageChangedAction = languageChangedAction == null ? () -> { } : languageChangedAction;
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
        // 自定义标题栏
        HBox customTitleBar = new HBox();
        customTitleBar.setPadding(new Insets(0, 12, 0, 16));
        customTitleBar.setSpacing(0);
        customTitleBar.getStyleClass().add("title-bar");
        customTitleBar.setAlignment(javafx.geometry.Pos.CENTER_LEFT);

        Label logo = new Label("", EasyIcons.layers());
        logo.getStyleClass().add("app-logo");

        // 窗口标题
        Label titleLabel = new Label("EasyDeploy");
        titleLabel.getStyleClass().add("app-title");
        HBox.setMargin(titleLabel, new Insets(0, 8, 0, 8));

        // 添加菜单栏
        MenuBar menuBar = new MenuBar();

        // 刷新菜单
        Menu fileMenu = new Menu(Messages.get("menu.file"));
        MenuItem refreshItem = new MenuItem(Messages.get("common.refresh"), EasyIcons.refresh());
        refreshItem.setOnAction(e -> {
            fireRefreshEvent();
        });
        fileMenu.getItems().add(refreshItem);

        MenuItem backupItem = new MenuItem(Messages.get("menu.file.backup"), EasyIcons.history());
        backupItem.setOnAction(e -> {
            com.easy.deploy.ui.component.menu.backup.EasyBackupMenu backupMenu =
                new com.easy.deploy.ui.component.menu.backup.EasyBackupMenu(ownerStage);
            backupMenu.popupBackupMenu();
        });
        fileMenu.getItems().add(backupItem);

        // 创建设置菜单
        Menu settingsMenu = new Menu(Messages.get("menu.settings"));
        MenuItem preferencesItem = new MenuItem(Messages.get("menu.settings.repo"), EasyIcons.branch());
        MenuItem ideaSettingItem = new MenuItem(Messages.get("menu.settings.idea"), EasyIcons.sliders());
        MenuItem hostSettingItem = new MenuItem(Messages.get("menu.settings.host"), EasyIcons.server());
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
            MultiRepositoryConfig repo = event.getRepo();
            repoSwitcher.resetRepoList(repo);
        });
        this.easyIdeaSettingMenu = new EasyIdeaSettingMenu(ownerStage);

        // 创建仓库密码设置菜单项
        MenuItem credentialSettingItem = new MenuItem(Messages.get("menu.settings.credential"), EasyIcons.key());
        // 分支管理菜单事件
        preferencesItem.setOnAction(e -> popupRepoSettingMenu());
        ideaSettingItem.setOnAction(e -> popupIdeaSettingMenu());
        credentialSettingItem.setOnAction(e -> popupRepoCredentialSettingMenu());
        MenuItem languageItem = new MenuItem(Messages.get("menu.settings.language"), EasyIcons.globe());
        languageItem.setOnAction(e -> showLanguageDialog());
        DesktopMcpService mcp = SpringContextUtil.getBean(DesktopMcpService.class);
        MenuItem mcpItem = new MenuItem(Messages.get("ui.mcp.title"), EasyIcons.terminal());
        mcpItem.setOnAction(event -> McpDialog.show(ownerStage, mcp));
        settingsMenu.getItems().addAll(preferencesItem, hostSettingItem, ideaSettingItem,
                credentialSettingItem, mcpItem, languageItem);

        Button mcpStatus = new Button("MCP");
        mcpStatus.getStyleClass().add("icon-button");
        mcpStatus.setMinWidth(Region.USE_PREF_SIZE);
        mcpStatus.setOnAction(event -> mcpItem.fire());
        mcp.setStatusListener(() -> Platform.runLater(() -> {
            boolean running = mcp.running();
            boolean failed = !running && mcp.startupError() != null && !mcp.startupError().isBlank();
            String state = Messages.get(running ? "ui.mcp.running" : failed ? "ui.mcp.failed" : "ui.mcp.stopped");
            String description = mcpItem.getText() + " · " + state;
            mcpStatus.setAccessibleText(description);
            mcpStatus.setTooltip(new Tooltip(description));
            mcpStatus.setGraphic(EasyIcons.dot(Color.web(running ? "#18794E" : failed ? "#B42318" : "#8796AD")));
        }));
        HBox.setMargin(mcpStatus, new Insets(0, 6, 0, 0));

        this.hostSettingMenu = new EasyHostSettingMenu(ownerStage);

        hostSettingItem.setOnAction(e -> popupHostSettingMenu());
//        settingsMenu.getItems().add(hostSettingItem);

        // 创建帮助菜单
        Menu helpMenu = new Menu(Messages.get("menu.help"));
        MenuItem aboutItem = new MenuItem(Messages.get("menu.help.about"), EasyIcons.info());
        aboutItem.setOnAction(e -> showAboutDialog());
        helpMenu.getItems().add(aboutItem);

        // 将所有菜单添加到菜单栏
        menuBar.getMenus().addAll(fileMenu, settingsMenu, helpMenu);

        // 窗口控制按钮：最小化 / 最大化 / 关闭，提供可达名称与提示
        this.minimizeButton = new Button();
        this.minimizeButton.setGraphic(com.easy.deploy.ui.component.common.EasyIcons.minimize());
        this.minimizeButton.getStyleClass().add("window-button");
        this.minimizeButton.setAccessibleText(Messages.get("menu.window.minimize"));
        this.minimizeButton.setTooltip(new Tooltip(Messages.get("menu.window.minimize")));

        Button maximizeButton = new Button();
        maximizeButton.setGraphic(com.easy.deploy.ui.component.common.EasyIcons.maximize());

        maximizeButton.getStyleClass().add("window-button");
        maximizeButton.setAccessibleText(Messages.get("menu.window.maximize"));
        maximizeButton.setTooltip(new Tooltip(Messages.get("menu.window.maximize")));
        maximizeButton.setOnAction(e -> ownerStage.setMaximized(!ownerStage.isMaximized()));

        Button closeButton = new Button();
        closeButton.setGraphic(com.easy.deploy.ui.component.common.EasyIcons.close());

        closeButton.getStyleClass().addAll("window-button", "close");
        closeButton.setAccessibleText(Messages.get("menu.window.close"));
        closeButton.setTooltip(new Tooltip(Messages.get("menu.window.close")));
        closeButton.setOnAction(e -> {
            Platform.exit();
            System.exit(0);
        });

        // 刷新按钮（图标 + 刷新 F5 文案）
        Button refreshButton = new Button(Messages.get("menu.window.refresh"));
        javafx.scene.shape.SVGPath refreshIcon = com.easy.deploy.ui.component.common.EasyIcons.refresh();

        refreshButton.setGraphic(refreshIcon);
        refreshButton.getStyleClass().addAll("icon-button", "secondary");
        refreshButton.setAccessibleText(Messages.get("menu.window.refresh"));
        refreshButton.setOnAction(e -> fireRefreshEvent());

        Button backups = new Button(Messages.get("menu.file.backup"), EasyIcons.history());
        backups.getStyleClass().add("icon-button");
        backups.setOnAction(event -> backupItem.fire());
        HBox.setMargin(backups, new Insets(0, 6, 0, 0));

        // 标题栏布局
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        // 标题栏切换仓库
        repoSwitcher = new RepoSwitcher(configRegistry, multiRepoManager, this::fireRepoChangedEvent, this::popupRepoSettingMenu);
        MultiRepositoryConfig currentRepo = multiRepoManager.getCurrentRepo();
        repoSwitcher.resetRepoList(currentRepo);
        // 小于1360px时隐藏完整仓库路径，保证主要操作不被遮挡
        Label repoLabel = repoSwitcher.getRepoLabel();
        repoLabel.visibleProperty().bind(ownerStage.widthProperty().greaterThanOrEqualTo(1360));
        repoLabel.managedProperty().bind(repoLabel.visibleProperty());
        Region titleSeparator = new Region();
        titleSeparator.getStyleClass().add("title-separator");
        HBox.setMargin(titleSeparator, new Insets(0, 8, 0, 8));
        javafx.scene.shape.SVGPath branchIcon = com.easy.deploy.ui.component.common.EasyIcons.branch();

        // Let repository details shrink first so menu names and actions stay readable.
        titleLabel.setMinWidth(Region.USE_PREF_SIZE);
        menuBar.setMinWidth(Region.USE_PREF_SIZE);
        backups.setMinWidth(Region.USE_PREF_SIZE);
        refreshButton.setMinWidth(Region.USE_PREF_SIZE);
        Label branch = repoSwitcher.getBranchLabel();
        branch.setGraphic(branchIcon);
        branch.setMinWidth(0);
        branch.setMaxWidth(300);
        branch.setTextOverrun(OverrunStyle.CENTER_ELLIPSIS);
        Tooltip branchTooltip = new Tooltip();
        branchTooltip.textProperty().bind(branch.textProperty());
        branch.setTooltip(branchTooltip);
        HBox.setMargin(branch, new Insets(0, 0, 0, 10));
        repoLabel.setMinWidth(0);
        repoLabel.setMaxWidth(310);
        repoLabel.setTextOverrun(OverrunStyle.CENTER_ELLIPSIS);
        branch.getStyleClass().addAll("tag", "branch");
        HBox.setMargin(repoLabel, new Insets(0, 0, 0, 12));
        HBox.setMargin(refreshButton, new Insets(0, 8, 0, 0));
        customTitleBar.getChildren().addAll(logo, titleLabel, menuBar, titleSeparator,
                repoSwitcher.getComboBox(), branch, repoLabel, spacer,
                mcpStatus, backups, refreshButton, this.minimizeButton, maximizeButton, closeButton);
        return customTitleBar;
    }

    /**
     * 语言设置：跟随系统 / 简体中文 / English，保存后立即刷新当前界面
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
        hint.getStyleClass().add("field-hint");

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
            if (!MainFrame.canReloadNow()) {
                showErrorAlert(Messages.get("menu.language.deploymentActive"));
                return;
            }
            try {
                languageManager.saveLanguage(selected);
            } catch (Exception ex) {
                log.error(Messages.log("menu.log.languageSaveFailed"), selected, ex);
                showErrorAlert(Messages.get("menu.language.saveFailed", ex.getMessage()));
                return;
            }
            Messages.setLocale(selected.toLocale());
            try {
                languageChangedAction.run();
                com.easy.deploy.ui.component.common.EasyToast.success(ownerStage,
                        Messages.get("menu.language.saved"));
            } catch (Exception ex) {
                log.error(Messages.log("menu.log.languageRefreshFailed"), selected, ex);
                showErrorAlert(Messages.get("menu.language.refreshFailed", ex.getMessage()));
            }
        });

        HBox buttons = new HBox(10, saveButton, cancelButton);
        VBox root = new VBox(12, systemButton, zhButton, enButton, hint, buttons);
        root.setPadding(new Insets(20));
        com.easy.deploy.ui.component.common.WindowChrome.installWithHeader(dialog, root, 360, 220);
        dialog.showAndWait();
    }

    private void showAboutDialog() {
        Alert aboutAlert = com.easy.deploy.ui.component.common.EasyAlert.create(Alert.AlertType.INFORMATION);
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
        repoSwitcher.setRepoText(text);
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
