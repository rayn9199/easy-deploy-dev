package com.easy.deploy.ui.main;

import com.easy.deploy.core.i18n.Messages;

import javafx.scene.image.Image;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.easy.deploy.core.deploy.bean.EasyDeployFile;
import com.easy.deploy.core.deploy.event.EasyDeployEvent;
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
import javafx.collections.ObservableList;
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
    private VBox deploySummaryCard;
    private ProgressBar deploySummaryProgress;
    private Label commitCountLabel;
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

        // 添加拖拽事件实现窗口移动
        final Delta dragDelta = new Delta();
        customTitleBar.setOnMousePressed(mouseEvent -> {
            dragDelta.x = stage.getX() - mouseEvent.getScreenX();
            dragDelta.y = stage.getY() - mouseEvent.getScreenY();
        });
        customTitleBar.setOnMouseDragged(mouseEvent -> {
            // 最大化状态下不拖动窗口位置
            if (stage.isMaximized()) {
                return;
            }
            stage.setX(mouseEvent.getScreenX() + dragDelta.x);
            stage.setY(mouseEvent.getScreenY() + dragDelta.y);
        });


        EasySearchPane easySearchPane = new EasySearchPane();
        easySearchPane.show();
        easySearchPane.getSearchField().getStyleClass().add("search-field");
        easySearchPane.getSearchField().setMaxWidth(Double.MAX_VALUE);
        javafx.scene.shape.SVGPath searchIcon = com.easy.deploy.ui.component.common.EasyIcons.search();
        searchIcon.setMouseTransparent(true);
        StackPane searchBox = new StackPane(easySearchPane.getSearchField(), searchIcon);
        searchBox.setPrefWidth(570);
        searchBox.setMaxWidth(570);
        StackPane.setAlignment(searchIcon, javafx.geometry.Pos.CENTER_RIGHT);
        StackPane.setMargin(searchIcon, new Insets(0, 10, 0, 0));
        HBox.setHgrow(searchBox, Priority.NEVER);

        revisionTable = new EasyCommitLogPan();
        revisionTable.show();
        addVersionSelectListener(revisionTable.getTableView());
        easySearchPane.getSearchField().textProperty().addListener((observable, oldValue, newValue) -> {
            revisionTable.search(newValue);
            updateCommitCountLabel();
        });

        Label commitTitle = new Label(Messages.get("main.commitLog"));
        commitTitle.getStyleClass().add("section-header");
        commitCountLabel = new Label();
        commitCountLabel.getStyleClass().add("section-count");
        Label multiSelectHint = new Label(Messages.get("main.multiSelectHint"));
        multiSelectHint.getStyleClass().add("field-hint");
        HBox commitMeta = new HBox(10, commitTitle, commitCountLabel);
        commitMeta.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        commitMeta.setMinWidth(152);
        commitMeta.setPrefWidth(152);
        HBox commitHeader = new HBox(10, commitMeta, searchBox, multiSelectHint, spacer());
        HBox.setMargin(multiSelectHint, new Insets(0, 0, 0, 6));
        commitHeader.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        commitHeader.getStyleClass().add("card-header-with-field");
        Label commitSelectionLabel = new Label(Messages.get("main.noCommitSelected"));
        commitSelectionLabel.getStyleClass().add("field-hint");
        Label commitDiffHint = new Label(Messages.get("main.commitDiffHint"));
        commitDiffHint.getStyleClass().add("field-hint");
        HBox commitFooter = new HBox(10, commitSelectionLabel, spacer(), commitDiffHint);
        commitFooter.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        commitFooter.getStyleClass().add("card-footer");
        VBox commitCard = new VBox(commitHeader, revisionTable.getTableView(), commitFooter);
        commitCard.getStyleClass().add("card");
        commitCard.setPrefHeight(340);
        commitCard.setMinHeight(180);
        VBox.setVgrow(revisionTable.getTableView(), Priority.ALWAYS);
        revisionTable.getTableView().getItems().addListener(
                (ListChangeListener<CommitLogEntity>) change -> updateCommitCountLabel());
        revisionTable.getTableView().getSelectionModel().getSelectedItems().addListener(
                (ListChangeListener<CommitLogEntity>) change -> commitSelectionLabel.setText(
                        change.getList().isEmpty() ? Messages.get("main.noCommitSelected")
                                : Messages.get("main.commitsSelected", change.getList().size())));
        updateCommitCountLabel();

        commitFileTable = new EasyCommitFileListPan();
        commitFileTable.show();
        Label commitFilesTitle = new Label(Messages.get("main.commitFiles"));
        commitFilesTitle.getStyleClass().add("section-header");
        HBox commitFilesHeader = new HBox(10, commitFilesTitle, spacer(), commitFileTable.getCountLabel());
        commitFilesHeader.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        commitFilesHeader.getStyleClass().add("card-header");
        VBox commitFilesCard = new VBox(commitFilesHeader, commitFileTable.getTableView());
        commitFilesCard.getStyleClass().add("card");
        commitFilesCard.setPrefHeight(264);
        commitFilesCard.setMinHeight(160);
        VBox.setVgrow(commitFileTable.getTableView(), Priority.ALWAYS);

        localFileTable = new EasyLocalFileListPan();
        localFileTable.show();
        Label localTitle = new Label(Messages.get("main.localChanges"));
        localTitle.getStyleClass().add("section-header");
        localFileTable.getCountLabel().getStyleClass().add("count-badge");
        HBox localHeader = new HBox(10, localTitle, localFileTable.getCountLabel(), spacer(),
                localFileTable.getSelectedCountLabel());
        localHeader.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        localHeader.getStyleClass().add("card-header");
        Label localFooterText = new Label(Messages.get("main.localChangesHint"));
        localFooterText.getStyleClass().add("field-hint");
        HBox localFooter = new HBox(localFooterText);
        localFooter.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        localFooter.getStyleClass().add("card-footer");
        VBox localCard = new VBox(localHeader, localFileTable.getTableView(), localFooter);
        localCard.getStyleClass().add("card");
        localCard.setPrefHeight(292);
        localCard.setMinHeight(180);
        VBox.setVgrow(localFileTable.getTableView(), Priority.ALWAYS);

        VBox leftContent = new VBox(16, commitCard, commitFilesCard, localCard);
        leftContent.setMinWidth(480);
        HBox.setHgrow(leftContent, Priority.ALWAYS);
        VBox.setVgrow(localCard, Priority.ALWAYS);

        serverHostPan = new EasyServerHostPan();
        serverHostPan.show();
        serverHostPan.setManageHostsAction(menuPan::popupHostSettingMenu);
        serverHostPan.getTableView().setMinHeight(150);
        TableView<HostServerConfig> serverTable = serverHostPan.getTableView();
        serverTable.getStyleClass().add("server-table");
        Label deployTargetTitle = new Label(Messages.get("main.deployTargets"));
        deployTargetTitle.getStyleClass().add("section-header");
        Button manageHostsButton = serverHostPan.getManageHostsButton();
        manageHostsButton.getStyleClass().add("link-button");
        manageHostsButton.setText(Messages.get("main.manageHosts"));
        HBox targetHeader = new HBox(10, deployTargetTitle, spacer(), manageHostsButton);
        targetHeader.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        targetHeader.getStyleClass().add("card-header");
        Label environmentLabel = new Label(Messages.get("main.targetEnvironment"));
        environmentLabel.getStyleClass().add("field-hint");
        serverHostPan.getSelectionSummaryLabel().getStyleClass().add("section-count");
        serverHostPan.getEnvironmentComboBox().setPrefWidth(264);
        serverHostPan.getEnvironmentComboBox().setMaxWidth(264);
        HBox environmentBox = new HBox(8, environmentLabel, serverHostPan.getEnvironmentComboBox(),
                spacer(), serverHostPan.getSelectionSummaryLabel());
        environmentBox.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        environmentBox.setPadding(new Insets(0, 16, 12, 16));
        HBox.setHgrow(serverHostPan.getEnvironmentComboBox(), Priority.ALWAYS);
        CheckBox selectAllCheckBox = serverHostPan.getSelectAllCheckBox();
        selectAllCheckBox.setText(Messages.get("main.selectAll"));
        Label selectServersHint = new Label(Messages.get("main.selectServersToDeploy"));
        selectServersHint.getStyleClass().add("field-hint");
        HBox selectAllFooter = new HBox(8, selectAllCheckBox, spacer(), selectServersHint);
        selectAllFooter.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        selectAllFooter.getStyleClass().add("card-footer");
        Label connectionNote = new Label(Messages.get("main.connectionNote"));
        connectionNote.getStyleClass().add("field-hint");
        VBox.setMargin(connectionNote, new Insets(0, 16, 12, 16));
        VBox deployTargetCard = new VBox(targetHeader, environmentBox, serverTable, selectAllFooter, connectionNote);
        deployTargetCard.getStyleClass().add("card");
        deployTargetCard.setPrefHeight(348);
        deployTargetCard.setMinHeight(280);
        VBox.setVgrow(serverTable, Priority.ALWAYS);

        Label summaryTitle = new Label(Messages.get("main.deploySummaryTitle"));
        summaryTitle.getStyleClass().add("section-header");
        summaryStateTag = new Label();
        HBox summaryHeader = new HBox(10, summaryTitle, spacer(), summaryStateTag);
        summaryHeader.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        summaryHeader.getStyleClass().add("card-header");
        deploySummaryContent = new VBox(10);
        deploySummaryContent.setPadding(new Insets(4, 16, 12, 16));
        deploySummaryProgress = new ProgressBar(0);
        deploySummaryProgress.setMaxWidth(Double.MAX_VALUE);
        deploySummaryProgress.setVisible(false);
        VBox.setMargin(deploySummaryProgress, new Insets(0, 16, 12, 16));
        deploySummaryCard = new VBox(summaryHeader, deploySummaryContent, deploySummaryProgress);
        deploySummaryCard.getStyleClass().add("card");
        deploySummaryCard.setPrefHeight(180);
        deploySummaryCard.setMinHeight(180);

        EasyDeployLogPan logPan = EasyDeployLogPan.getInstance();
        logPan.refreshLocale();
        logPan.log(Messages.get("main.appStarted"));
        VBox logView = logPan.getLogView();
        logView.getStyleClass().add("card");
        logView.setMinHeight(110);
        logView.setPrefHeight(280);

        deployHintLabel = new Label();
        deployHintLabel.setWrapText(false);
        deployHintLabel.getStyleClass().add("field-hint");
        deployButton = new Button(Messages.get("main.deploy"));
        deployButton.getStyleClass().add(EasyTheme.BTN_PRIMARY);
        deployButton.setMaxWidth(Double.MAX_VALUE);
        javafx.scene.shape.SVGPath uploadIcon = com.easy.deploy.ui.component.common.EasyIcons.upload();
        uploadIcon.setStroke(javafx.scene.paint.Color.WHITE);

        deployButton.setGraphic(uploadIcon);
        Button packageOnlyButton = new Button(Messages.get("main.packageOnly"));
        packageOnlyButton.getStyleClass().add(EasyTheme.BTN_SECONDARY);
        packageOnlyButton.setPrefWidth(92);
        HBox buttonRow = new HBox(8, packageOnlyButton, deployButton);
        buttonRow.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        HBox.setHgrow(deployButton, Priority.ALWAYS);
        VBox bottomBar = new VBox(12, deployHintLabel, buttonRow);
        bottomBar.setPadding(new Insets(12, 0, 0, 0));

        VBox rightContent = new VBox(16, deployTargetCard, deploySummaryCard, logView, bottomBar);
        rightContent.setMinWidth(516);
        rightContent.setPrefWidth(516);
        rightContent.setMaxWidth(516);
        VBox.setVgrow(logView, Priority.ALWAYS);
        serverHostPan.getSelectionSummaryLabel().textProperty().addListener((obs, oldValue, newValue) -> {
            retryModel = null;
            updateDeployButtonState();
        });
        commitFileTable.getTableView().getSelectionModel().getSelectedItems().addListener(
                (ListChangeListener<CommitLogFile>) change -> {
                    retryModel = null;
                    updateDeployButtonState();
                });
        localFileTable.getTableView().getSelectionModel().getSelectedItems().addListener(
                (ListChangeListener<CommitLogFile>) change -> {
                    retryModel = null;
                    updateDeployButtonState();
                });
        updateDeployButtonState();

        HBox workspace = new HBox(16, leftContent, rightContent);
        workspace.setPadding(new Insets(16));
        workspace.getStyleClass().add("workspace-content");

        // 加载覆盖层 刷新时显示
        loadingOverlay = new StackPane();
        ProgressIndicator progressIndicator = new ProgressIndicator();
        loadingOverlay.getChildren().add(progressIndicator);
        loadingOverlay.setStyle("-fx-background-color: rgba(0, 0, 0, 0.5);"); // 半透明背景
        loadingOverlay.setVisible(false); // 初始隐藏覆盖层

        // 绑定覆盖层尺寸到主内容区域
        StackPane root = new StackPane(workspace);
        root.getStyleClass().add("workspace-root");
        loadingOverlay.prefWidthProperty().bind(root.widthProperty());
        loadingOverlay.prefHeightProperty().bind(root.heightProperty());

        root.getChildren().add(loadingOverlay);

        // 根布局 BorderPane：顶部自定义标题栏，中央工作区
        BorderPane mainLayout = new BorderPane();
        mainLayout.getStyleClass().add("app-background");
        mainLayout.setTop(customTitleBar);
        mainLayout.setCenter(root);

        double sceneWidth = stage.getScene() == null ? UIConstant.FRAME_WIDTH : stage.getScene().getWidth();
        double sceneHeight = stage.getScene() == null ? UIConstant.FRAME_HEIGHT : stage.getScene().getHeight();
        Scene scene = new Scene(mainLayout, sceneWidth, sceneHeight);
        EasyTheme.apply(scene);

        // 无边框窗口补齐：最小尺寸、边缘缩放、双击标题栏最大化
        stage.setMinWidth(1120);
        stage.setMinHeight(640);
        WindowChrome.enableResize(stage, mainLayout);
        WindowChrome.enableMaximizeOnDoubleClick(stage, customTitleBar);

        scene.setOnKeyPressed(event -> {
            // F5，或 Cmd+R（macOS）/ Ctrl+R：Mac 键盘上 F5 需要配合 fn 键
            if (event.getCode() == KeyCode.F5 || (event.getCode() == KeyCode.R && event.isShortcutDown())) {
                refresh();
            }
        });

        stage.setScene(scene);
        stage.show();


        deployButton.setOnAction(event -> {
            // 失败后主按钮变为“重试失败服务器”，成功后为“再次发布”
            if (retryModel != null && retryModel.failedCount() > 0) {
                retryDeployment(retryModel, logPan);
                return;
            }
            List<EasyDeployFile> easyDeployFileList = collectDeployFiles(commitFileTable, localFileTable, logPan);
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
            List<EasyDeployFile> easyDeployFileList = collectDeployFiles(commitFileTable, localFileTable, logPan);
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
                logPan.log(Messages.get("main.packageFailed"));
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
        deploymentInProgress = false;
        Platform.runLater(this::updateDeployButtonState);
    }

    private void updateDeployButtonState() {
        if (deployButton == null || serverHostPan == null) {
            return;
        }
        int hostCount = serverHostPan.getSelectedHostCount();
        int fileCount = commitFileTable.getSelectedFileList().size()
                + localFileTable.getSelectedFileList().size();
        boolean hasFiles = fileCount > 0;
        boolean ready = hasFiles && hostCount > 0;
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
            deployHintLabel.setText(Messages.get("main.readySummary", fileCount, hostCount));
        }
        updateDeploySummary(fileCount, hostCount, ready);
    }

    /** 部署摘要卡片内容：步骤提示 / 就绪 / 进行中 / 结果 */
    private void updateDeploySummary(int fileCount, int hostCount, boolean ready) {
        deploySummaryContent.getChildren().clear();
        deploySummaryProgress.setVisible(false);
        if (deploymentInProgress && runningModel != null) {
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
                    setSummaryTag("success", Messages.get("main.deployTag.allSuccess"));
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
                    line.setText("✗ " + name + ": " + reason);
                    line.getStyleClass().add("text-error");
                } else {
                    line.setText("✓ " + name);
                    line.getStyleClass().add("text-success");
                }
                line.getStyleClass().add("field-hint");
                deploySummaryContent.getChildren().add(line);
            }
            if (state == DeploymentUiModel.UiState.PARTIAL_FAILURE) {
                Label note = secondaryText(Messages.get("main.resultPartialNote"));
                deploySummaryContent.getChildren().add(note);
            }
            return;
        }
        if (ready) {
            setSummaryTag("success", Messages.get("main.deployTag.ready"));
            Label title = boldText(Messages.get("main.deployReadySummary", fileCount, hostCount));
            deploySummaryContent.getChildren().add(title);
            deploySummaryContent.getChildren().add(secondaryText(Messages.get("main.deployReadyNote")));
            return;
        }
        summaryStateTag.setText(Messages.get("main.deployTag.pending"));
        summaryStateTag.getStyleClass().removeAll("success", "warning", "error", "info", "neutral");
        if (!summaryStateTag.getStyleClass().contains("tag")) {
            summaryStateTag.getStyleClass().add("tag");
        }
        if (!summaryStateTag.getStyleClass().contains("neutral")) {
            summaryStateTag.getStyleClass().add("neutral");
        }
        Label title = boldText(Messages.get("main.deployStepsTitle"));
        Label step1 = secondaryText(Messages.get("main.deployStep1"));
        Label step2 = secondaryText(Messages.get("main.deployStep2"));
        deploySummaryContent.getChildren().addAll(title, step1, step2);
        deploySummaryContent.getChildren().add(secondaryText(Messages.get("main.deployReadyNote")));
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

    private void updateCommitCountLabel() {
        if (commitCountLabel != null && revisionTable != null) {
            commitCountLabel.setText(java.text.NumberFormat.getInstance().format(revisionTable.getRowCount()));
        }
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
        EasyHostDeployProgressListener progressListener = progress -> {
            model.onProgress(progress);
            if (model.isFinished()) {
                Platform.runLater(() -> {
                    EasyFileDeployer.removeHostDeployProgressListener(listenerRef.get());
                    activeProgressListener = null;
                    runningModel = null;
                    retryModel = model;
                    finishDeploymentAction();
                });
            } else {
                Platform.runLater(this::updateDeployButtonState);
            }
        };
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
            logPan.log(Messages.get("main.deployFailed"));
            logPan.log(e.getMessage());
            runningModel = null;
            finishDeploymentAction();
            log.error(Messages.log("main.log.deployFailed"), e);
        }
    }

    /**
     * 重试只包含失败主机的新计划；再次发布生成新的计划 ID
     */
    private void retryDeployment(DeploymentUiModel previousModel, EasyDeployLogPan logPan) {
        DeploymentPlan retryPlan = previousModel.retryPlan(deploymentRevision.incrementAndGet());
        if (retryPlan == null) {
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

    /**
     * 收集选中的提交文件和本地文件，转换为待发布文件列表
     *
     * @param commitFileTable 提交文件表格
     * @param localFileTable  本地文件表格
     * @param logPan          日志面板
     * @return 待发布文件列表，返回 null 表示无可用文件
     */
    private List<EasyDeployFile> collectDeployFiles(EasyCommitFileListPan commitFileTable, EasyLocalFileListPan localFileTable, EasyDeployLogPan logPan) {
        List<CommitLogFile> commitLogList = new ArrayList<>();
        commitLogList.addAll(commitFileTable.getSelectedFileList());
        commitLogList.addAll(localFileTable.getSelectedFileList());
        Optional<List<EasyDeployFile>> fileOpt = commitLogList.stream()
                .map(CommitLogFile::getEasyDeployFileList)
                .reduce((c1, c2) -> {
                    List<EasyDeployFile> list = new ArrayList<>();
                    list.addAll(c1);
                    list.addAll(c2);
                    return list;
                });
        List<EasyDeployFile> easyDeployFileList = null;
        if (fileOpt.isPresent()) {
            easyDeployFileList = fileOpt.get();
        }
        if (easyDeployFileList == null || easyDeployFileList.isEmpty()) {
            logPan.log(Messages.get("main.selectFiles"));
            return null;
        }
        return easyDeployFileList;
    }

    public void addVersionSelectListener(TableView<CommitLogEntity> tableView) {
        tableView.getSelectionModel().getSelectedItems().addListener((ListChangeListener<CommitLogEntity>) change -> {
            Set<CommitLogFile> commitLogFileSet = new HashSet<>();
            String commitId = null;
            while (change.next()) {
                ObservableList<? extends CommitLogEntity> list = change.getList();
                List<CommitLogEntity> entityList = new ArrayList<>(list);
                // 如果只选中一个提交记录，保存其commitId用于代码对比
                if (entityList.size() == 1) {
                    commitId = entityList.get(0).getCommitId();
                }
                for (CommitLogEntity entity : entityList) {
                    commitLogFileSet.addAll(entity.getLogFileList());
                }
            }
            ArrayList<CommitLogFile> commitLogFileList = new ArrayList<>(commitLogFileSet);
            DeployFileTransformer.fillDeployInfo(commitLogFileList);
            commitFileTable.refreshData(commitLogFileList, commitId);
        });
    }

    /**
     * 显示加载覆盖层
     */
    private void showLoadingOverlay(StackPane loadingOverlay) {
        Platform.runLater(() -> loadingOverlay.setVisible(true));
    }

    /**
     * 隐藏加载覆盖层
     */
    private void hideLoadingOverlay(StackPane loadingOverlay) {
        Platform.runLater(() -> loadingOverlay.setVisible(false));
    }

    private void refresh() {
        showLoadingOverlay(loadingOverlay); // 显示加载覆盖层
        TableView.TableViewSelectionModel<CommitLogEntity> selectionModel = revisionTable.getTableView().getSelectionModel();
        int selectedIndex = selectionModel.getSelectedIndex();
        if (selectedIndex >= 0) {
            selectionModel.clearSelection(selectedIndex);
        }
        Task<Void> revisionRefreshTask = createRefreshTask(revisionTable::refresh);
        Task<Void> localFileRefreshTask = createRefreshTask(localFileTable::refresh);

        AtomicInteger counter = new AtomicInteger(2);
        Platform.runLater(serverHostPan::refresh);
        revisionRefreshTask.setOnSucceeded(e -> processAfterTaskComplete(counter)); // 隐藏覆盖层
        revisionRefreshTask.setOnFailed(e -> processAfterTaskComplete(counter)); // 处理任何异常后隐藏覆盖层

        localFileRefreshTask.setOnSucceeded(e -> processAfterTaskComplete(counter)); // 隐藏覆盖层
        localFileRefreshTask.setOnFailed(e -> processAfterTaskComplete(counter)); // 处理任何异常后隐藏覆盖层

        Platform.runLater(() -> {
            new Thread(revisionRefreshTask).start();
            new Thread(localFileRefreshTask).start();
        });
    }

    private void processAfterTaskComplete(AtomicInteger counter) {
        int i = counter.decrementAndGet();
        if (i == 0) {
            hideLoadingOverlay(loadingOverlay);
            EasyDeployLogPan.getInstance().log(Messages.get("main.workspaceRefreshed",
                    revisionTable.getRowCount(), localFileTable.getTableView().getItems().size()));
        }
    }

    /**
     * 创建一个后台任务，用于运行耗时刷新逻辑
     */
    private Task<Void> createRefreshTask(Runnable refreshLogic) {
        return new Task<Void>() {
            @Override
            protected Void call() {
            refreshLogic.run();
            return null;
            }
        };
    }

    private static class Delta {
        double x, y;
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