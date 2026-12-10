package com.easy.deploy.ui.main;

import com.easy.deploy.core.i18n.Messages;

import javafx.scene.image.Image;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.easy.deploy.core.deploy.bean.EasyDeployFile;
import com.easy.deploy.core.deploy.event.EasyDeployEvent;
import com.easy.deploy.core.deploy.event.EasyDeployListener;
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
import com.easy.deploy.ui.component.menu.EasyMenuPan;
import com.easy.deploy.ui.constant.UIConstant;
import com.easy.deploy.ui.event.EasyMenuClickedEvent;
import com.easy.deploy.ui.event.EasyMenuClickedListener;
import com.easy.deploy.ui.event.EasyRepoChangedEvent;

import java.io.InputStream;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

public class MainFrame {

    private static final Logger log = LoggerFactory.getLogger(MainFrame.class);

    private EasyCommitFileListPan commitFileTable;

    private EasyLocalFileListPan localFileTable;

    private StackPane loadingOverlay;

    private EasyCommitLogPan revisionTable;

    private EasyServerHostPan serverHostPan;

    private Button deployButton;
    private Label deployHintLabel;
    private boolean deploymentInProgress;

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

        // 移除默认的窗口标题栏
        stage.initStyle(StageStyle.UNDECORATED);

        EasyMenuPan menuPan = new EasyMenuPan(stage);
        HBox customTitleBar = menuPan.show();

        // 全局错误信息提示
        EasyGlobalAlertUtils.addListener((message -> {
            Alert aboutAlert = new Alert(Alert.AlertType.ERROR);
            aboutAlert.setTitle(Messages.get("main.errorTitle"));
            aboutAlert.setHeaderText(null);
            aboutAlert.setContentText(message);
            aboutAlert.showAndWait();
        }));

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
            stage.setX(mouseEvent.getScreenX() + dragDelta.x);
            stage.setY(mouseEvent.getScreenY() + dragDelta.y);
        });


        // 左右内容区域和主窗口布局
        GridPane leftPane = new GridPane();
        leftPane.setPadding(new Insets(5, 0, 5, 0));
        leftPane.setVgap(10);
        leftPane.setMinWidth(UIConstant.FRAME_WIDTH * UIConstant.LEFT_PAN_WIDTH);
        leftPane.setMaxWidth(UIConstant.FRAME_WIDTH * UIConstant.LEFT_PAN_WIDTH);

        // 提交记录搜索框 支持关键字搜索和文件名搜索
        EasySearchPane easySearchPane = new EasySearchPane();
        HBox filterBox = easySearchPane.show();
        leftPane.add(filterBox, 0, 0);
        // 提交记录表格
        revisionTable = new EasyCommitLogPan();
        revisionTable.show();
        // 设置提交记录表格高度
        revisionTable.getTableView().setMinHeight(UIConstant.FRAME_HEIGHT * 0.32);
        revisionTable.getTableView().setMaxHeight(UIConstant.FRAME_HEIGHT * 0.32);
        // 添加提交记录选中事件监听
        addVersionSelectListener(revisionTable.getTableView());
        // 添加搜索事件
        easySearchPane.getSearchField().textProperty().addListener((observable, oldValue, newValue) -> revisionTable.search(newValue));
        easySearchPane.getSearchField().setMinHeight(25);
        easySearchPane.getSearchField().setMaxHeight(25);

        // 提交记录关联的文件列表
        commitFileTable = new EasyCommitFileListPan();
        commitFileTable.show();

        // 本地未提交的文件列表
        localFileTable = new EasyLocalFileListPan();
        localFileTable.show();

        VBox leftContent = new VBox(10, revisionTable.getTableView(), commitFileTable.getTableView(), localFileTable.getTableView());
        VBox.setVgrow(revisionTable.getTableView(), Priority.ALWAYS);
        VBox.setVgrow(commitFileTable.getTableView(), Priority.ALWAYS);
        leftPane.add(leftContent, 0, 1);
        if (UIConstant.DEBUG) {
            leftPane.setStyle("-fx-border-color: red");
        }
        GridPane.setVgrow(leftContent, Priority.ALWAYS);

        VBox rightPane = new VBox(10);
        rightPane.setMinWidth(UIConstant.FRAME_WIDTH * (1-UIConstant.LEFT_PAN_WIDTH) - 15);
        rightPane.setMaxWidth(UIConstant.FRAME_WIDTH * (1-UIConstant.LEFT_PAN_WIDTH) - 15);
        rightPane.setPadding(new Insets(5, 0, 5, 0));
        if (UIConstant.DEBUG) {
            rightPane.setStyle("-fx-border-color: red");
        }
        // 服务器列表
        serverHostPan = new EasyServerHostPan();
        serverHostPan.show();
        serverHostPan.setManageHostsAction(menuPan::popupHostSettingMenu);
        serverHostPan.getTableView().setMinHeight(UIConstant.FRAME_HEIGHT * 0.28);
        TableView<HostServerConfig> serverTable = serverHostPan.getTableView();
        Label environmentLabel = new Label(Messages.get("main.targetEnvironment"));
        HBox environmentBox = new HBox(8, environmentLabel, serverHostPan.getEnvironmentComboBox(),
                serverHostPan.getManageHostsButton());
        environmentBox.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        HBox.setHgrow(serverHostPan.getEnvironmentComboBox(), Priority.ALWAYS);
        deployHintLabel = new Label();
        deployHintLabel.setWrapText(true);
        VBox serverSection = new VBox(6, environmentBox, serverHostPan.getSelectionSummaryLabel(),
                serverTable, deployHintLabel);
        VBox.setVgrow(serverTable, Priority.ALWAYS);

        // 操作日志
        EasyDeployLogPan logPan = EasyDeployLogPan.getInstance();

        // 发布按钮和打包按钮
        deployButton = new Button(Messages.get("main.deploy"));
        deployButton.setMaxWidth(Double.MAX_VALUE);
        Button packageOnlyButton = new Button(Messages.get("main.packageOnly"));
        packageOnlyButton.setMaxWidth(Double.MAX_VALUE);
        HBox buttonBox = new HBox(5, deployButton, packageOnlyButton);
        HBox.setHgrow(deployButton, Priority.ALWAYS);
        HBox.setHgrow(packageOnlyButton, Priority.ALWAYS);
        rightPane.getChildren().addAll(serverSection, logPan.getLogArea(), buttonBox);
        VBox.setVgrow(logPan.getLogArea(), Priority.ALWAYS);
        VBox.setVgrow(serverSection, Priority.ALWAYS);
        serverHostPan.getSelectionSummaryLabel().textProperty().addListener((obs, oldValue, newValue) -> updateDeployButtonState());
        commitFileTable.getTableView().getSelectionModel().getSelectedItems().addListener(
                (ListChangeListener<CommitLogFile>) change -> updateDeployButtonState());
        localFileTable.getTableView().getSelectionModel().getSelectedItems().addListener(
                (ListChangeListener<CommitLogFile>) change -> updateDeployButtonState());
        updateDeployButtonState();

        StackPane root = new StackPane();
        HBox mainContent = new HBox(5);
        mainContent.getChildren().addAll(leftPane, rightPane);
        mainContent.setPadding(new Insets(0, 5, 5, 5));
        if (UIConstant.DEBUG) {
            mainContent.setStyle("-fx-border-color: green;");
        }
        HBox.setHgrow(leftPane, Priority.ALWAYS);
        HBox.setHgrow(rightPane, Priority.ALWAYS);

        // 加载覆盖层 刷新时显示
        loadingOverlay = new StackPane();
        ProgressIndicator progressIndicator = new ProgressIndicator();
        loadingOverlay.getChildren().add(progressIndicator);
        loadingOverlay.setStyle("-fx-background-color: rgba(0, 0, 0, 0.5);"); // 半透明背景
        loadingOverlay.setVisible(false); // 初始隐藏覆盖层

        // 绑定覆盖层尺寸到主内容区域
        loadingOverlay.prefWidthProperty().bind(root.widthProperty());
        loadingOverlay.prefHeightProperty().bind(root.heightProperty());

        root.getChildren().addAll(mainContent, loadingOverlay);
//        root.setStyle("-fx-border-color: red;");

        VBox mainLayout = new VBox();
        mainLayout.getChildren().addAll(customTitleBar, root);

        Scene scene = new Scene(mainLayout, UIConstant.FRAME_WIDTH, UIConstant.FRAME_HEIGHT);

        scene.setOnKeyPressed(event -> {
            // F5，或 Cmd+R（macOS）/ Ctrl+R：Mac 键盘上 F5 需要配合 fn 键
            if (event.getCode() == KeyCode.F5 || (event.getCode() == KeyCode.R && event.isShortcutDown())) {
                refresh();
            }
        });

        stage.setScene(scene);
        stage.show();


        deployButton.setOnAction(event -> {
            List<EasyDeployFile> easyDeployFileList = collectDeployFiles(commitFileTable, localFileTable, logPan);
            List<HostServerConfig> allSelectedHosts = serverHostPan.getAllSelectedHosts();
            if (easyDeployFileList == null || allSelectedHosts.isEmpty()) {
                updateDeployButtonState();
                return;
            }
            AtomicInteger counter = new AtomicInteger(allSelectedHosts.size());
            final EasyDeployListener[] listeners = new EasyDeployListener[2];
            Runnable completed = () -> {
                if (counter.decrementAndGet() == 0) {
                    EasyFileDeployer.removeHostDeploySuccessListener(listeners[0]);
                    EasyFileDeployer.removeHostDeployFailedListener(listeners[1]);
                    finishDeploymentAction();
                }
            };
            listeners[0] = ignoredEvent -> completed.run();
            listeners[1] = ignoredEvent -> completed.run();
            EasyFileDeployer.addHostDeploySuccessListener(listeners[0]);
            EasyFileDeployer.addHostDeployFailedListener(listeners[1]);
            beginDeploymentAction();
            logPan.log(Messages.get("main.deployStart"));
            try {
                EasyFileDeployer.deploy(easyDeployFileList, allSelectedHosts, false);
            } catch (Exception e) {
                EasyFileDeployer.removeHostDeploySuccessListener(listeners[0]);
                EasyFileDeployer.removeHostDeployFailedListener(listeners[1]);
                logPan.log(Messages.get("main.deployFailed"));
                logPan.log(e.getMessage());
                finishDeploymentAction();
                log.error(Messages.log("main.log.deployFailed"), e);
            }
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
            MultiRepositoryConfig currentRepo = (MultiRepositoryConfig) event.getSource();
            menuPan.setRepoText(currentRepo.getRepositoryConfig().getLocalRepoRoot());
            this.refresh();
        });

        // 检查是否已经配置仓库，未配置则弹出配置窗口
        MultiRepoManager multiRepoManager = SpringContextUtil.getBean(MultiRepoManager.class);
        MultiRepositoryConfig currentRepo = multiRepoManager.getCurrentRepo();
        if (currentRepo == null) {
            menuPan.popupRepoSettingMenu();
        } else {
            this.refresh();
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
        boolean hasFiles = !commitFileTable.getSelectedFileList().isEmpty()
                || !localFileTable.getSelectedFileList().isEmpty();
        deployButton.setText(hostCount > 0 ? Messages.get("main.deployToServers", hostCount)
                : Messages.get("main.deploy"));
        deployButton.setDisable(deploymentInProgress || hostCount == 0 || !hasFiles);
        if (deploymentInProgress) {
            deployHintLabel.setText(Messages.get("main.deployInProgress"));
        } else if (hostCount == 0 && !hasFiles) {
            deployHintLabel.setText(Messages.get("main.deployNeedsFilesAndServers"));
        } else if (hostCount == 0) {
            deployHintLabel.setText(Messages.get("main.selectServer"));
        } else if (!hasFiles) {
            deployHintLabel.setText(Messages.get("main.selectFiles"));
        } else {
            deployHintLabel.setText(Messages.get("main.deployReady", hostCount));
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
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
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
        Alert alert = new Alert(alertType);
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