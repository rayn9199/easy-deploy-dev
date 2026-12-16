package com.easy.deploy.ui.main;

import com.easy.deploy.core.i18n.Messages;

import javafx.scene.image.Image;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.easy.deploy.core.deploy.bean.EasyDeployFile;
import com.easy.deploy.core.deploy.event.EasyDeployListener;
import com.easy.deploy.core.deploy.event.EasyHostDeployProgressListener;
import com.easy.deploy.core.deploy.executor.EasyFileDeployer;
import com.easy.deploy.core.deploy.executor.ZipFileUploader;
import com.easy.deploy.core.deploy.transform.DeployFileTransformer;
import com.easy.deploy.core.global.event.alert.EasyGlobalAlertUtils;
import com.easy.deploy.core.reader.beans.CommitLogEntity;
import com.easy.deploy.core.reader.beans.CommitLogFile;
import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.easy.deploy.core.reader.beans.config.MultiRepositoryConfig;
import com.easy.deploy.core.reader.manager.MultiRepoManager;
import com.easy.deploy.update.UpdateManager;
import com.easy.deploy.util.SpringContextUtil;
import javafx.application.Platform;
import javafx.collections.ListChangeListener;
import javafx.beans.binding.Bindings;
import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.input.KeyEvent;
import javafx.scene.shape.SVGPath;
import javafx.stage.Screen;
import com.easy.deploy.ui.component.common.EasyIcons;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.*;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import com.easy.deploy.ui.component.*;
import com.easy.deploy.ui.component.common.WindowChrome;
import com.easy.deploy.ui.component.menu.EasyMenuPan;
import com.easy.deploy.ui.constant.UIConstant;
import com.easy.deploy.ui.deploy.DeploymentConfirmDialog;
import com.easy.deploy.ui.deploy.DeploymentPlan;
import com.easy.deploy.ui.deploy.DeploymentUiModel;
import com.easy.deploy.ui.event.EasyMenuClickedEvent;
import com.easy.deploy.ui.event.EasyMenuClickedListener;
import com.easy.deploy.ui.event.EasyRepoChangedEvent;
import com.easy.deploy.ui.theme.EasyTheme;

import java.io.InputStream;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

public class MainFrame {

    private static final Logger log = LoggerFactory.getLogger(MainFrame.class);
    private static MainFrame activeInstance;

    private com.easy.deploy.core.global.event.alert.EasyGlobalAlertListener globalAlertListener;
    private EasyHostDeployProgressListener activeProgressListener;
    private EasyCommitFileListPan commitFileTable;

    private EasyLocalFileListPan localFileTable;

    private StackPane loadingOverlay;

    private EasyCommitLogPan revisionTable;

    private EasyServerHostPan serverHostPan;

    private Button deployButton;
    private Label deployHintLabel;
    private Label summaryStateTag;
    private VBox deploySummaryContent;
    private Button packageOnlyButton;
    private TabPane fileTabs;
    private Tab commitTab;
    private Label fileHint;
    private double logPosition = 0.79;
    private int refreshRevision;
    private ProgressBar deploySummaryProgress;
    private boolean deploymentInProgress;
    /** 部署计划修订号：每次构建计划或重试时递增，用于过期校验 */
    private final AtomicInteger deploymentRevision = new AtomicInteger();
    /** 正在执行的部署模型（进度展示） */
    private DeploymentUiModel runningModel;
    /** 上次部署结果模型：失败后用于“重试失败服务器” */
    private DeploymentUiModel retryModel;

    public void start(Stage stage) {
        stage.setTitle("EasyDeploy");
        // 设置程序图标
        try {
            InputStream resourceAsStream = getClass().getClassLoader().getResourceAsStream("icons/app_icon.png");
            if (resourceAsStream != null) {
                stage.getIcons().add(new Image(resourceAsStream));
            }
        } catch (Exception e) {
            log.warn(Messages.log("main.log.iconLoadFailed"), e.getMessage());
            // 如果图标文件不存在，不设置图标，使用系统默认图标
        }

        if (!stage.isShowing()) {
            stage.initStyle(StageStyle.UNDECORATED);
        }

        EasyMenuPan menuPan = new EasyMenuPan(stage, () -> MainFrame.reload(stage));
        HBox customTitleBar = menuPan.show();

        // 全局错误信息提示
        globalAlertListener = message -> {
            Alert aboutAlert = com.easy.deploy.ui.component.common.EasyAlert.create(Alert.AlertType.ERROR);
            aboutAlert.setTitle(Messages.get("main.errorTitle"));
            aboutAlert.setHeaderText(null);
            aboutAlert.setContentText(message);
            aboutAlert.showAndWait();
        };
        EasyGlobalAlertUtils.addListener(globalAlertListener);

        // 最小化
        menuPan.getMinimizeButton().setOnAction(e -> stage.setIconified(true));
        menuPan.addListener(new EasyMenuClickedListener() {
            @Override
            public void onRefresh(EasyMenuClickedEvent event) {
                refresh();
            }

            @Override
            public void onEasyRepoChanged(EasyRepoChangedEvent event) {
                refresh();
            }
        });

        WindowChrome.enableDrag(stage, customTitleBar);
        EasySearchPane search = new EasySearchPane();
        revisionTable = new EasyCommitLogPan();
        revisionTable.show();
        commitFileTable = new EasyCommitFileListPan();
        commitFileTable.show();
        localFileTable = new EasyLocalFileListPan();
        localFileTable.show();
        serverHostPan = new EasyServerHostPan();
        serverHostPan.show();
        serverHostPan.setManageHostsAction(menuPan::popupHostSettingMenu);

        SplitPane sources = new SplitPane(commitPanel(search), filePanel());
        sources.setOrientation(Orientation.VERTICAL);
        sources.setDividerPositions(0.51);
        sources.getStyleClass().add("workspace-split");
        sources.setMinWidth(564);
        HBox.setHgrow(sources, Priority.ALWAYS);
        addVersionSelectListener(revisionTable.getTableView());

        VBox destination = new VBox(14, targetPanel(), summaryPanel());
        VBox.setVgrow(destination.getChildren().getFirst(), Priority.ALWAYS);
        destination.setMinWidth(390);
        destination.setMaxWidth(510);
        HBox panels = new HBox(16, sources, destination);
        destination.prefWidthProperty().bind(panels.widthProperty().multiply(0.335));
        panels.setMinHeight(424);

        EasyDeployLogPan logPan = EasyDeployLogPan.getInstance();
        logPan.refreshLocale();
        logPan.log(Messages.get("main.appStarted"));
        VBox logView = logPan.getLogView();
        SplitPane workspace = new SplitPane(panels, logView);
        workspace.setOrientation(Orientation.VERTICAL);
        workspace.getStyleClass().add("workspace-split");
        workspace.setDividerPositions(0.79);
        logPan.setOnCollapse(collapsed -> {
            if (collapsed) {
                logPosition = workspace.getDividerPositions()[0];
            }
            workspace.setDividerPositions(collapsed ? 1.0 : logPosition);
        });

        serverHostPan.setOnSelectionChanged(this::selectionChanged);
        commitFileTable.setOnSelectionChanged(this::selectionChanged);
        localFileTable.setOnSelectionChanged(this::selectionChanged);
        updateDeployButtonState();

        loadingOverlay = new StackPane(new ProgressIndicator());
        loadingOverlay.getStyleClass().add("loading-overlay");
        loadingOverlay.setVisible(false);
        StackPane root = new StackPane(workspace, loadingOverlay);
        root.getStyleClass().add("workspace-root");
        BorderPane mainLayout = new BorderPane(root);
        mainLayout.getStyleClass().add("app-background");
        mainLayout.setTop(customTitleBar);
        var bounds = Screen.getPrimary().getVisualBounds();
        double sceneWidth = stage.getScene() == null ? Math.min(UIConstant.FRAME_WIDTH, bounds.getWidth() * 0.95)
                : stage.getScene().getWidth();
        double sceneHeight = stage.getScene() == null ? Math.min(UIConstant.FRAME_HEIGHT, bounds.getHeight() * 0.94)
                : stage.getScene().getHeight();
        Scene scene = EasyTheme.apply(new Scene(mainLayout, sceneWidth, sceneHeight));
        stage.setMinWidth(1020);
        stage.setMinHeight(610);
        WindowChrome.enableResize(stage, mainLayout);
        WindowChrome.enableMaximizeOnDoubleClick(stage, customTitleBar);
        scene.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.F && event.isShortcutDown()) {
                search.getSearchField().requestFocus();
                search.getSearchField().selectAll();
                event.consume();
            } else if (event.getCode() == KeyCode.F5 || (event.getCode() == KeyCode.R && event.isShortcutDown())) {
                refresh();
                event.consume();
            }
        });
        customTitleBar.getChildren().stream().filter(node -> node instanceof MenuBar || node instanceof ComboBox<?>)
                .forEach(node -> node.disableProperty().bind(revisionTable.getTableView().disableProperty()));
        stage.setScene(scene);
        stage.show();

        deployButton.setOnAction(event -> {
            // 失败后主按钮变为“重试失败服务器”，成功后为“再次发布”
            if (retryModel != null && retryModel.failedCount() > 0) {
                retryDeployment(stage, retryModel, logPan);
                return;
            }
            List<EasyDeployFile> easyDeployFileList = collectDeployFiles(logPan);
            List<HostServerConfig> allSelectedHosts = serverHostPan.getAllSelectedHosts();
            if (easyDeployFileList == null || allSelectedHosts.isEmpty()) {
                updateDeployButtonState();
                return;
            }
            DeploymentPlan plan = buildDeploymentPlan(easyDeployFileList, allSelectedHosts);
            if (!DeploymentConfirmDialog.confirm(stage, plan)) {
                return;
            }
            executeDeployment(plan, logPan);
        });

        // 仅打包：只将代码打包成 zip，不发布到服务器
        packageOnlyButton.setOnAction(event -> {
            List<EasyDeployFile> easyDeployFileList = collectDeployFiles(logPan);
            if (easyDeployFileList == null) {
                return;
            }
            final EasyDeployListener[] listeners = new EasyDeployListener[2];
            Runnable completed = () -> {
                ZipFileUploader.removePackageSuccessListener(listeners[0]);
                ZipFileUploader.removePackageFailedListener(listeners[1]);
                finishDeploymentAction();
            };
            listeners[0] = ignoredEvent -> completed.run();
            listeners[1] = ignoredEvent -> completed.run();
            ZipFileUploader.addPackageSuccessListener(listeners[0]);
            ZipFileUploader.addPackageFailedListener(listeners[1]);
            beginDeploymentAction();
            logPan.log(Messages.get("main.packageStart"));
            try {
                ZipFileUploader zipFileUploader = new ZipFileUploader(easyDeployFileList);
                zipFileUploader.upload(easyDeployFileList, new ArrayList<>(), false);
            } catch (Exception e) {
                ZipFileUploader.removePackageSuccessListener(listeners[0]);
                ZipFileUploader.removePackageFailedListener(listeners[1]);
                logPan.error(Messages.get("main.packageFailed"));
                logPan.log(e.getMessage());
                finishDeploymentAction();
                log.error(Messages.log("main.log.packageFailed"), e);
            }
        });

        menuPan.getRepoSettingMenu().addEasyRepoChangedListener(event -> {
            MultiRepositoryConfig currentRepo = event.getRepo();
            // 删除当前仓库后事件源为null：清空仓库展示并刷新工作区
            if (currentRepo == null) {
                menuPan.setRepoText("");
            } else {
                menuPan.setRepoText(currentRepo.getRepositoryConfig().getLocalRepoRoot());
            }
            this.refresh();
        });

        // 检查是否已经配置仓库，未配置则弹出配置窗口
        MultiRepoManager multiRepoManager = SpringContextUtil.getBean(MultiRepoManager.class);
        MultiRepositoryConfig currentRepo = multiRepoManager.getCurrentRepo();
        if (currentRepo == null) {
            menuPan.popupRepoSettingMenu();
        } else {
            logPan.log(Messages.get("main.repoLoaded", currentRepo.getRepo()));
            this.refresh();
        }
        activeInstance = this;

    }

    private VBox commitPanel(EasySearchPane search) {
        TableView<CommitLogEntity> commits = revisionTable.getTableView();
        Label title = sectionTitle("main.commitLog", EasyIcons.history());
        Label count = new Label();
        count.getStyleClass().add("count-badge");
        count.textProperty().bind(Bindings.size(commits.getItems()).asString());
        Label hint = secondaryText(Messages.get("main.multiSelectHint"));
        hint.setWrapText(false);
        hint.visibleProperty().bind(commits.widthProperty().greaterThan(735));
        hint.managedProperty().bind(hint.visibleProperty());
        HBox header = header(title, count, spacer(), hint, search);
        search.disableProperty().bind(commits.disableProperty());
        search.getSearchField().textProperty().addListener((obs, old, query) -> revisionTable.search(query));
        commits.setMinHeight(75);
        commits.setFixedCellSize(38);
        VBox.setVgrow(commits, Priority.ALWAYS);
        VBox panel = new VBox(header, commits);
        panel.setMinHeight(166);
        panel.getStyleClass().add("card");
        return panel;
    }

    private VBox filePanel() {
        Tab localTab = fileTab("main.localChanges", localFileTable);
        commitTab = fileTab("main.commitFiles", commitFileTable);
        fileTabs = new TabPane(commitTab, localTab);
        fileTabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        fileTabs.getStyleClass().add("file-tabs");
        fileTabs.setMinHeight(112);
        VBox.setVgrow(fileTabs, Priority.ALWAYS);
        Label hint = secondaryText(Messages.get("file.selectionHint"));
        hint.setWrapText(false);
        fileHint = new Label();
        fileHint.getStyleClass().add("section-count");
        HBox footer = new HBox(8, hint, spacer(), fileHint);
        footer.setAlignment(Pos.CENTER_LEFT);
        footer.getStyleClass().add("card-footer");
        VBox panel = new VBox(fileTabs, footer);
        panel.setMinHeight(185);
        panel.getStyleClass().add("card");
        return panel;
    }

    private Tab fileTab(String title, EasyFileListPan files) {
        Label text = new Label(Messages.get(title));
        HBox tabTitle = new HBox(8, text, files.getCountLabel());
        tabTitle.setAlignment(Pos.CENTER_LEFT);
        Tab tab = new Tab();
        tab.setGraphic(tabTitle);
        tab.setContent(files.getTableView());
        tab.setTooltip(new Tooltip(Messages.get("main.localChangesHint")));
        files.getTableView().setFixedCellSize(40);
        files.getTableView().setMinHeight(64);
        return tab;
    }

    private VBox targetPanel() {
        Button manage = serverHostPan.getManageHostsButton();
        manage.getStyleClass().add("link-button");
        manage.setText(Messages.get("main.manageHosts"));
        manage.setGraphic(EasyIcons.sliders());
        HBox header = header(sectionTitle("main.deployTargets", EasyIcons.server()), spacer(), manage);
        Label envLabel = secondaryText(Messages.get("main.targetEnvironment"));
        envLabel.setMinWidth(Region.USE_PREF_SIZE);
        ComboBox<String> environment = serverHostPan.getEnvironmentComboBox();
        environment.setMinWidth(120);
        environment.setPrefWidth(170);
        HBox.setHgrow(environment, Priority.ALWAYS);
        envLabel.setLabelFor(environment);
        HBox envRow = new HBox(12, envLabel, environment);
        envRow.setAlignment(Pos.CENTER_LEFT);
        envRow.setPadding(new Insets(0, 16, 14, 16));
        TableView<HostServerConfig> servers = serverHostPan.getTableView();
        servers.getStyleClass().add("server-table");
        servers.setMinHeight(88);
        servers.setFixedCellSize(56);
        VBox.setVgrow(servers, Priority.ALWAYS);
        Label selected = serverHostPan.getSelectionSummaryLabel();
        selected.getStyleClass().add("section-count");
        HBox footer = new HBox(8, serverHostPan.getSelectAllCheckBox(), spacer(), selected);
        serverHostPan.getSelectAllCheckBox().setText(Messages.get("main.selectAll"));
        footer.setAlignment(Pos.CENTER_LEFT);
        footer.getStyleClass().add("card-footer");
        VBox card = new VBox(header, envRow, servers, footer);
        card.getStyleClass().add("card");
        card.setMinHeight(220);
        return card;
    }

    private VBox summaryPanel() {
        summaryStateTag = new Label();
        HBox header = header(sectionTitle("main.deploySummaryTitle", EasyIcons.layers()), spacer(), summaryStateTag);
        deploySummaryContent = new VBox(5);
        ScrollPane body = new ScrollPane(deploySummaryContent);
        body.setFitToWidth(true);
        body.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        body.setMinHeight(38);
        VBox.setVgrow(body, Priority.ALWAYS);
        deploySummaryProgress = new ProgressBar(0);
        deploySummaryProgress.setMaxWidth(Double.MAX_VALUE);
        deploySummaryProgress.managedProperty().bind(deploySummaryProgress.visibleProperty());
        deployHintLabel = secondaryText("");
        deployHintLabel.setWrapText(false);
        deployHintLabel.setMinHeight(18);
        deployButton = new Button(Messages.get("main.deploy"), EasyIcons.upload());
        deployButton.getStyleClass().add(EasyTheme.BTN_PRIMARY);
        deployButton.setMaxWidth(Double.MAX_VALUE);
        packageOnlyButton = new Button(Messages.get("main.packageOnly"), EasyIcons.packageBox());
        packageOnlyButton.getStyleClass().add(EasyTheme.BTN_SECONDARY);
        packageOnlyButton.setMinWidth(Region.USE_PREF_SIZE);
        HBox buttons = new HBox(10, packageOnlyButton, deployButton);
        buttons.getStyleClass().add("deploy-buttons");
        HBox.setHgrow(deployButton, Priority.ALWAYS);
        VBox content = new VBox(8, body, deploySummaryProgress, deployHintLabel, buttons);
        content.setPadding(new Insets(0, 16, 16, 16));
        VBox.setVgrow(content, Priority.ALWAYS);
        VBox card = new VBox(header, content);
        card.getStyleClass().addAll("card", "summary-card");
        card.setMinHeight(184);
        card.setPrefHeight(194);
        return card;
    }

    private Label sectionTitle(String key, SVGPath icon) {
        Label title = new Label(Messages.get(key), icon);
        title.getStyleClass().add("section-header");
        title.setMinWidth(Region.USE_PREF_SIZE);
        return title;
    }

    private HBox header(Node... children) {
        HBox header = new HBox(10, children);
        header.setAlignment(Pos.CENTER_LEFT);
        header.getStyleClass().add("workspace-header");
        return header;
    }

    private void selectionChanged() {
        retryModel = null;
        updateDeployButtonState();
    }

    public static boolean canReloadNow() {
        return activeInstance == null || !activeInstance.deploymentInProgress;
    }

    public static void reload(Stage stage) {
        if (!Platform.isFxApplicationThread()) {
            Platform.runLater(() -> reload(stage));
            return;
        }
        boolean maximized = stage.isMaximized();
        boolean iconified = stage.isIconified();
        if (activeInstance != null) {
            activeInstance.close();
        }
        new MainFrame().start(stage);
        if (maximized) {
            stage.setMaximized(true);
        }
        if (iconified) {
            stage.setIconified(true);
        }
    }

    private void close() {
        ++refreshRevision;
        EasyGlobalAlertUtils.removeListener(globalAlertListener);
        if (serverHostPan != null) {
            serverHostPan.close();
        }
        if (commitFileTable != null) {
            commitFileTable.close();
        }
        if (localFileTable != null) {
            localFileTable.close();
        }
        if (activeProgressListener != null) {
            EasyFileDeployer.removeHostDeployProgressListener(activeProgressListener);
            activeProgressListener = null;
        }
        if (activeInstance == this) {
            activeInstance = null;
        }
    }

    private void beginDeploymentAction() {
        deploymentInProgress = true;
        updateDeployButtonState();
    }

    private void finishDeploymentAction() {
        Platform.runLater(() -> {
            deploymentInProgress = false;
            updateDeployButtonState();
        });
    }

    private void updateDeployButtonState() {
        if (deployButton == null || serverHostPan == null) {
            return;
        }
        int hostCount = serverHostPan.getSelectedHostCount();
        var sources = selectedSources();
        int fileCount = sources.stream().mapToInt(file -> file.getEasyDeployFileList().size()).sum();
        fileHint.setText(Messages.get("file.checkedCount", sources.size()));
        packageOnlyButton.setDisable(deploymentInProgress || fileCount == 0);
        boolean hasFiles = fileCount > 0;
        boolean ready = hasFiles && hostCount > 0;
        // File and host selections are fixed for the duration of the active plan.
        fileTabs.setDisable(deploymentInProgress);
        revisionTable.getTableView().setDisable(deploymentInProgress);
        serverHostPan.getTableView().setDisable(deploymentInProgress);
        serverHostPan.getSelectAllCheckBox().setDisable(deploymentInProgress || serverHostPan.getTableView().getItems().isEmpty());
        serverHostPan.getEnvironmentComboBox().setDisable(deploymentInProgress || serverHostPan.getEnvironmentComboBox().getItems().isEmpty());
        serverHostPan.getManageHostsButton().setDisable(deploymentInProgress);
        // 按钮文案与状态
        if (retryModel != null && retryModel.failedCount() > 0) {
            deployButton.setText(Messages.get("main.retryFailed", retryModel.failedCount()));
            deployButton.setDisable(deploymentInProgress);
        } else if (retryModel != null) {
            deployButton.setText(Messages.get("main.deployAgain"));
            deployButton.setDisable(deploymentInProgress || !ready);
        } else {
            deployButton.setText(hostCount > 0 ? Messages.get("main.deployToServers", hostCount)
                    : Messages.get("main.deploy"));
            deployButton.setDisable(deploymentInProgress || !ready);
        }
        // 底部状态提示
        if (deploymentInProgress) {
            deployHintLabel.setText(Messages.get("main.deployInProgress"));
        } else if (retryModel != null) {
            if (retryModel.failedCount() > 0) {
                deployHintLabel.setText(Messages.get("main.resultHintPartial",
                        retryModel.successCount(), retryModel.failedCount()));
            } else {
                deployHintLabel.setText(Messages.get("main.resultHintSuccess"));
            }
        } else if (!ready) {
            if (hostCount == 0 && !hasFiles) {
                deployHintLabel.setText(Messages.get("main.deployNeedsFilesAndServers"));
            } else if (hostCount == 0) {
                deployHintLabel.setText(Messages.get("main.selectServer"));
            } else {
                deployHintLabel.setText(Messages.get("main.selectFiles"));
            }
        } else {
            deployHintLabel.setText(Messages.get("main.deployReadyNote"));
        }
        updateDeploySummary(fileCount, hostCount, ready);
    }

    /** 部署摘要卡片内容：步骤提示 / 就绪 / 进行中 / 结果 */
    private void updateDeploySummary(int fileCount, int hostCount, boolean ready) {
        deploySummaryContent.getChildren().clear();
        deploySummaryProgress.setVisible(false);
        if (deploymentInProgress && runningModel == null) {
            setSummaryTag("info", Messages.get("main.deployTag.running"));
            deploySummaryContent.getChildren().add(boldText(Messages.get("main.packageStart")));
            deploySummaryProgress.setProgress(ProgressBar.INDETERMINATE_PROGRESS);
            deploySummaryProgress.setVisible(true);
            return;
        }
        if (deploymentInProgress) {
            setSummaryTag("info", Messages.get("main.deployTag.running"));
            int done = runningModel.successCount() + runningModel.failedCount();
            int total = runningModel.totalCount();
            Label title = boldText(Messages.get("main.deployRunning", done, total));
            deploySummaryContent.getChildren().add(title);
            deploySummaryProgress.setProgress(total == 0 ? 0 : (double) done / total);
            deploySummaryProgress.setVisible(true);
            return;
        }
        if (retryModel != null) {
            DeploymentUiModel.UiState state = retryModel.aggregate();
            switch (state) {
                case SUCCESS -> {
                    boolean warnings = retryModel.getHostDeployments().stream()
                            .anyMatch(host -> host.getState() == DeploymentUiModel.HostState.WARNING);
                    setSummaryTag(warnings ? "warning" : "success", Messages.get(warnings
                            ? "deploy.result.hostState.warning" : "main.deployTag.allSuccess"));
                    Label title = boldText(Messages.get("main.resultSuccess",
                            retryModel.successCount(), retryModel.totalCount()));
                    title.getStyleClass().add("text-success");
                    deploySummaryContent.getChildren().add(title);
                }
                case PARTIAL_FAILURE -> {
                    setSummaryTag("warning", Messages.get("main.deployTag.partial",
                            retryModel.successCount(), retryModel.failedCount()));
                    Label title = boldText(Messages.get("main.resultPartial"));
                    title.getStyleClass().add("text-warning");
                    deploySummaryContent.getChildren().add(title);
                }
                default -> {
                    setSummaryTag("error", Messages.get("main.deployTag.failure"));
                    Label title = boldText(Messages.get("main.resultFailure"));
                    title.getStyleClass().add("text-error");
                    deploySummaryContent.getChildren().add(title);
                }
            }
            // 逐服务器结果行：✓ 成功 / ✗ 失败原因
            for (DeploymentUiModel.HostDeployment deployment : retryModel.getHostDeployments()) {
                String name = deployment.getTarget().host().getDisplayName() != null
                        && !deployment.getTarget().host().getDisplayName().isBlank()
                        ? deployment.getTarget().host().getDisplayName()
                        : deployment.getTarget().host().getIp();
                Label line = new Label();
                if (deployment.getState() == DeploymentUiModel.HostState.FAILED) {
                    String reason = deployment.getMessage() != null && !deployment.getMessage().isBlank()
                            ? deployment.getMessage() : Messages.get("deploy.result.hostState.failed");
                    line.setText(name + " · " + reason);
                    line.setGraphic(EasyIcons.error());
                    line.getStyleClass().add("text-error");
                } else if (deployment.getState() == DeploymentUiModel.HostState.WARNING) {
                    line.setText(name + " · " + Messages.get("deploy.result.hostState.warning"));
                    line.setGraphic(EasyIcons.warning());
                    line.getStyleClass().add("text-warning");
                } else {
                    line.setText(name);
                    line.setGraphic(EasyIcons.check());
                    line.getStyleClass().add("text-success");
                }
                line.setWrapText(true);
                line.getStyleClass().add("field-hint");
                deploySummaryContent.getChildren().add(line);
            }
            if (state == DeploymentUiModel.UiState.PARTIAL_FAILURE) {
                Label note = secondaryText(Messages.get("main.resultPartialNote"));
                deploySummaryContent.getChildren().add(note);
            }
            return;
        }
        setSummaryTag(ready ? "success" : "neutral",
                Messages.get(ready ? "main.deployTag.ready" : "main.deployTag.pending"));
        HBox metrics = new HBox(10,
                metric(fileCount == 1 ? "main.file" : "main.files", fileCount, EasyIcons.file()),
                EasyIcons.arrowRight(),
                metric(hostCount == 1 ? "main.server" : "main.servers", hostCount, EasyIcons.server()));
        metrics.setAlignment(Pos.CENTER);
        metrics.getStyleClass().add("summary-metrics");
        deploySummaryContent.getChildren().add(metrics);
    }

    private HBox metric(String key, int count, SVGPath icon) {
        Label total = new Label(String.valueOf(count));
        total.getStyleClass().add("summary-number");
        HBox box = new HBox(8, icon, total, secondaryText(Messages.get(key)));
        box.setAlignment(Pos.CENTER);
        box.setPrefWidth(120);
        HBox.setHgrow(box, Priority.ALWAYS);
        return box;
    }

    private void setSummaryTag(String type, String text) {
        summaryStateTag.getStyleClass().removeAll("success", "warning", "error", "info", "neutral");
        if (!summaryStateTag.getStyleClass().contains("tag")) {
            summaryStateTag.getStyleClass().add("tag");
        }
        summaryStateTag.getStyleClass().add(type);
        summaryStateTag.setText(text);
    }

    private Label boldText(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("empty-state-title");
        label.setWrapText(true);
        return label;
    }

    private Label secondaryText(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("field-hint");
        label.setWrapText(true);
        return label;
    }

    private static Region spacer() {
        Region region = new Region();
        HBox.setHgrow(region, Priority.ALWAYS);
        return region;
    }

    /**
     * 基于当前文件与服务器选择创建不可变部署计划快照
     */
    private DeploymentPlan buildDeploymentPlan(List<EasyDeployFile> easyDeployFileList,
                                               List<HostServerConfig> selectedHosts) {
        MultiRepoManager multiRepoManager = SpringContextUtil.getBean(MultiRepoManager.class);
        MultiRepositoryConfig currentRepo = multiRepoManager.getCurrentRepo();
        String repoId = currentRepo != null ? currentRepo.getRepo() : "";
        String repoRoot = currentRepo != null && currentRepo.getRepositoryConfig() != null
                ? currentRepo.getRepositoryConfig().getLocalRepoRoot() : "";
        String environment = serverHostPan.getEnvironmentComboBox().getValue();
        List<DeploymentPlan.PlannedHost> targets = selectedHosts.stream()
                .map(host -> new DeploymentPlan.PlannedHost(
                        DeploymentPlan.stableHostId(host), DeploymentPlan.snapshot(host),
                        incrementalSyncOf(host), hooksConfigured(host)))
                .toList();
        return new DeploymentPlan(repoId, repoRoot, null, easyDeployFileList, targets, environment,
                deploymentRevision.incrementAndGet());
    }

    /**
     * 按部署计划执行：绑定逐服务器进度监听器，摘要卡片实时更新进度，
     * 结果按服务器呈现在摘要卡片，监听器在成功、失败和异常路径都会被移除。
     */
    private void executeDeployment(DeploymentPlan plan, EasyDeployLogPan logPan) {
        DeploymentUiModel model = new DeploymentUiModel(plan);
        runningModel = model;
        java.util.concurrent.atomic.AtomicReference<EasyHostDeployProgressListener> listenerRef =
                new java.util.concurrent.atomic.AtomicReference<>();
        EasyHostDeployProgressListener progressListener = progress -> Platform.runLater(() -> {
            if (runningModel != model || !model.onProgress(progress)) return;
            if (model.isFinished()) {
                EasyFileDeployer.removeHostDeployProgressListener(listenerRef.get());
                activeProgressListener = null;
                runningModel = null;
                retryModel = model;
                finishDeploymentAction();
            } else {
                updateDeployButtonState();
            }
        });
        listenerRef.set(progressListener);
        activeProgressListener = progressListener;
        EasyFileDeployer.addHostDeployProgressListener(progressListener);
        beginDeploymentAction();
        logPan.log(Messages.get("main.deployStart"));
        List<HostServerConfig> targetHosts = plan.getTargets().stream()
                .map(DeploymentPlan.PlannedHost::host)
                .collect(Collectors.toList());
        try {
            EasyFileDeployer.deploy(plan.getFiles(), targetHosts, false);
        } catch (Exception e) {
            EasyFileDeployer.removeHostDeployProgressListener(progressListener);
            activeProgressListener = null;
            logPan.error(Messages.get("main.deployFailed"));
            logPan.log(e.getMessage());
            runningModel = null;
            finishDeploymentAction();
            log.error(Messages.log("main.log.deployFailed"), e);
        }
    }

    /**
     * 重试只包含失败主机的新计划；再次发布生成新的计划 ID
     */
    private void retryDeployment(Stage stage, DeploymentUiModel previousModel, EasyDeployLogPan logPan) {
        DeploymentPlan retryPlan = previousModel.retryPlan(deploymentRevision.incrementAndGet());
        if (retryPlan == null || !DeploymentConfirmDialog.confirm(stage, retryPlan)) {
            return;
        }
        logPan.log(Messages.get("main.deployRetry", retryPlan.getTargets().size()));
        executeDeployment(retryPlan, logPan);
    }

    /** 主机增量同步开关快照（未配置默认开启，与部署执行行为一致） */
    private static boolean incrementalSyncOf(HostServerConfig host) {
        com.easy.deploy.core.reader.beans.config.EasyHostHookConfig config = hookConfigOf(host);
        return config == null || config.isIncrementalSyncEnabled();
    }

    /** 主机是否配置了前置/后置钩子 */
    private static boolean hooksConfigured(HostServerConfig host) {
        com.easy.deploy.core.reader.beans.config.EasyHostHookConfig config = hookConfigOf(host);
        return config != null && (config.hasPreHook() || config.hasPostHook());
    }

    private static com.easy.deploy.core.reader.beans.config.EasyHostHookConfig hookConfigOf(HostServerConfig host) {
        try {
            com.easy.deploy.core.reader.manager.db.HostHookDAO dao =
                    SpringContextUtil.getBean(com.easy.deploy.core.reader.manager.db.HostHookDAO.class);
            return dao.findByHostId(host.getId());
        } catch (Exception e) {
            return null;
        }
    }

    private List<CommitLogFile> selectedSources() {
        return FileSelection.merge(commitFileTable.getSelectedFileList(), localFileTable.getSelectedFileList());
    }

    private List<EasyDeployFile> collectDeployFiles(EasyDeployLogPan logPan) {
        List<EasyDeployFile> files = selectedSources().stream()
                .flatMap(file -> file.getEasyDeployFileList().stream()).toList();
        if (files.isEmpty()) {
            logPan.log(Messages.get("main.selectFiles"));
            return null;
        }
        return files;
    }

    private void addVersionSelectListener(TableView<CommitLogEntity> table) {
        table.getSelectionModel().getSelectedItems().addListener((ListChangeListener<CommitLogEntity>) change -> {
            List<? extends CommitLogEntity> commits = change.getList();
            String id = commits.size() == 1 ? commits.getFirst().getCommitId() : null;
            List<CommitLogFile> files = FileSelection.merge(commits.stream()
                    .flatMap(commit -> commit.getLogFileList().stream()).toList(), List.of());
            if (!commits.isEmpty()) {
                DeployFileTransformer.fillDeployInfo(files);
                fileTabs.getSelectionModel().select(commitTab);
            }
            commitFileTable.refreshData(files, id);
        });
    }

    private void refresh() {
        if (deploymentInProgress) return;
        int request = ++refreshRevision;
        serverHostPan.refresh();
        revisionTable.displayCommits(List.of());
        localFileTable.displayFiles(List.of());
        MultiRepoManager manager = SpringContextUtil.getBean(MultiRepoManager.class);
        if (manager.getCurrentRepo() == null) {
            loadingOverlay.setVisible(false);
            return;
        }
        loadingOverlay.setVisible(true);
        AtomicInteger remaining = new AtomicInteger(2);
        load(request, remaining, revisionTable::readCommits, revisionTable::displayCommits);
        load(request, remaining, localFileTable::readFiles, localFileTable::displayFiles);
    }

    // Ignore late results from the previous repository, even if it finishes last.
    private <T> void load(int request, AtomicInteger remaining, java.util.function.Supplier<List<T>> read,
                          java.util.function.Consumer<List<T>> display) {
        Task<List<T>> task = new Task<>() {
            @Override protected List<T> call() { return read.get(); }
        };
        task.setOnSucceeded(event -> {
            if (request == refreshRevision) {
                try {
                    display.accept(task.getValue());
                } finally {
                    finishRefresh(remaining);
                }
            }
        });
        task.setOnFailed(event -> {
            if (request == refreshRevision) {
                EasyDeployLogPan.getInstance().error(Messages.get("main.refreshFailed", task.getException().getMessage()));
                finishRefresh(remaining);
            }
        });
        Thread.ofPlatform().daemon().start(task);
    }

    private void finishRefresh(AtomicInteger remaining) {
        if (remaining.decrementAndGet() == 0) {
            loadingOverlay.setVisible(false);
            EasyDeployLogPan.getInstance().log(Messages.get("main.workspaceRefreshed",
                    revisionTable.getRowCount(), localFileTable.getTableView().getItems().size()));
        }
    }

    public void updateAlert() {
        Alert alert = com.easy.deploy.ui.component.common.EasyAlert.create(Alert.AlertType.CONFIRMATION);
        alert.setTitle(Messages.get("main.update.title"));
        alert.setHeaderText(Messages.get("main.update.found"));

        // 获取按钮并自定义文本
        ButtonType updateButton = new ButtonType(Messages.get("main.update.upgrade"));
        ButtonType dontSaveButton = new ButtonType(Messages.get("main.update.later"));

        alert.getButtonTypes().setAll(updateButton, dontSaveButton);

        Optional<ButtonType> result = alert.showAndWait();

        if (result.isPresent()) {
            if (result.get() == updateButton) {
                UpdateManager updateManager = SpringContextUtil.getBean(UpdateManager.class);
                boolean updateResult = updateManager.update();
                updateResultAlert(updateResult);
            } else if (result.get() == dontSaveButton) {
                log.info(Messages.log("main.log.updateDeclined"));
            } else {
                log.info(Messages.log("main.log.updateCancelled"));
            }
        }
    }

    public void updateResultAlert(boolean success) {
        Alert.AlertType alertType = success ? Alert.AlertType.INFORMATION : Alert.AlertType.ERROR;
        Alert alert = com.easy.deploy.ui.component.common.EasyAlert.create(alertType);
        alert.setTitle(Messages.get("main.update.title"));
        if (success) {
            alert.setHeaderText(Messages.get("main.update.success"));
        } else {
            alert.setHeaderText(Messages.get("main.update.failed"));
        }

        // 获取按钮并自定义文本
        ButtonType confirmButton = new ButtonType(Messages.get("common.ok"));

        alert.getButtonTypes().setAll(confirmButton);

        Optional<ButtonType> result = alert.showAndWait();

        if (result.isPresent()) {
            if (result.get() == confirmButton) {
                System.exit(0);
            }
        }
    }

}