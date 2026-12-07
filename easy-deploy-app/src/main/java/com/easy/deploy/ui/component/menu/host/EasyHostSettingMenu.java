package com.easy.deploy.ui.component.menu.host;

import com.easy.deploy.core.global.event.bean.EasyResult;
import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.core.global.event.constant.EasyEventConstant;
import com.easy.deploy.core.global.event.manager.EasyNoticeEventManager;
import com.easy.deploy.core.global.event.notice.EasyNoticeEvent;
import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.easy.deploy.core.reader.beans.config.MultiEnvHostServerConfig;
import com.easy.deploy.core.reader.manager.MultiEnvManager;
import com.easy.deploy.core.reader.registry.ConfigRegistry;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;

public class EasyHostSettingMenu {
    private static final Logger log = LoggerFactory.getLogger(EasyHostSettingMenu.class);
    private final Stage ownerStage;

    private List<String> groupList = new ArrayList<>();

    // 数据模型
    private final ObservableList<String> leftItems = FXCollections.observableArrayList(groupList);

    ListView<String> groupListView;

    private Stage settingsStage;

    private ObservableList<HostServerConfig> obsHostList;

    // 表格选项模型
    private TableView<HostServerConfig> tableView = new TableView<>();

    private final ConfigRegistry configRegistry;
    private final MultiEnvManager multiEnvManager;

    private final HostHookConfigStore hookConfigStore = new HostHookConfigStore();
    private HostEditDialog hostEditDialog;
    private HostImportExport hostImportExport;

    public EasyHostSettingMenu(Stage ownerStage, ConfigRegistry configRegistry, MultiEnvManager multiEnvManager) {
        this.ownerStage = ownerStage;
        this.configRegistry = configRegistry;
        this.multiEnvManager = multiEnvManager;
    }

    public EasyHostSettingMenu(Stage ownerStage) {
        this.ownerStage = ownerStage;
        ConfigRegistry tempConfigRegistry = null;
        MultiEnvManager tempMultiEnvManager = null;
        try {
            tempConfigRegistry = com.easy.deploy.util.SpringContextUtil.getBean(ConfigRegistry.class);
            tempMultiEnvManager = com.easy.deploy.util.SpringContextUtil.getBean(MultiEnvManager.class);
        } catch (Exception e) {
            log.error(Messages.log("host.log.springBeanUnavailable"), e);
        }
        this.configRegistry = tempConfigRegistry;
        this.multiEnvManager = tempMultiEnvManager;
    }

    public void popupSettingMenu() {
        // 创建一个新的窗口（Stage）
        settingsStage = new Stage();

        this.hostEditDialog = new HostEditDialog(ownerStage, settingsStage, multiEnvManager,
                hookConfigStore, this::refreshHost, this::fireHostChangedListener);
        this.hostImportExport = new HostImportExport(settingsStage, configRegistry, multiEnvManager,
                leftItems, this::refreshHost, this::fireHostChangedListener);

        // 设置窗口的标题
        settingsStage.setTitle(Messages.get("host.title"));

        // 设置窗口为模态窗口（阻塞主窗口的交互）
        settingsStage.initModality(Modality.WINDOW_MODAL);
        settingsStage.initOwner(ownerStage); // 设置父窗口为主窗口

        // 左侧布局
        VBox leftBox = createGroupPane();

        // 右侧布局
        VBox rightBox = createHostListPane();

        refreshHost();

        // 底部按钮
        HBox bottomBox = createBottomPane(settingsStage);

        MultiEnvHostServerConfig currentEnv = multiEnvManager.getCurrentEnv();
        if (currentEnv != null) {
            groupListView.getSelectionModel().select(currentEnv.getEnv());
        }

        // 主布局
        BorderPane root = new BorderPane();
        root.setLeft(leftBox);
        root.setCenter(rightBox);
        root.setBottom(bottomBox);

        // 设置场景
        Scene scene = new Scene(root, 1000, 400);
        settingsStage.setScene(scene);
        settingsStage.show();

        // 创建场景并设置到窗口
        settingsStage.setScene(scene);

        // 显示设置窗口
        settingsStage.show();
    }

    private VBox createGroupPane() {
        Map<String, MultiEnvHostServerConfig> hostServerConfigMap = configRegistry.getHostServerConfigMap();
        Set<String> hostEnvSet = hostServerConfigMap.keySet();
        leftItems.setAll(hostEnvSet);
        // TreeView（或列表视图替代）
        groupListView = new ListView<>(leftItems);
        groupListView.getSelectionModel().setSelectionMode(SelectionMode.SINGLE);
        // 顶部新增和删除按钮
        Button groupAddButton = new Button(Messages.get("host.group.add"));
        groupAddButton.setStyle("-fx-border-color: transparent;-fx-font-size:12;");
        Button groupDeleteButton = new Button(Messages.get("host.group.delete"));
        groupDeleteButton.setStyle("-fx-border-color: transparent;-fx-font-size:12;");

        // 新增分组按钮
        groupAddButton.setOnAction(e -> {
            popupAddHostGroupPan();
//            String newItem = "Item " + (leftItems.size() + 1);
//            leftItems.add(newItem);
        });
        // 删除分组按钮
        groupDeleteButton.setOnAction(e -> {
            String selectedItem = groupListView.getSelectionModel().getSelectedItem();
            if (selectedItem != null) {
                leftItems.remove(selectedItem);
                obsHostList.clear(); // 清空右侧数据
            }
        });

        // 监听左侧选择变化，联动更新右侧表格数据
        groupListView.getSelectionModel().selectedItemProperty().addListener((obs, oldVal, newVal) -> {
            if (newVal != null) {
                Map<String, MultiEnvHostServerConfig> newHostServerConfigMap = configRegistry.getHostServerConfigMap();
                MultiEnvHostServerConfig multiEnvHostServerConfig = newHostServerConfigMap.get(newVal);
                if (multiEnvHostServerConfig != null && multiEnvHostServerConfig.getHostServerConfigList() != null) {
                    obsHostList.setAll(multiEnvHostServerConfig.getHostServerConfigList());
                    multiEnvManager.switchTo(newVal);
                } else {
                    obsHostList.clear();
                }
                fireHostChangedListener();
            }
        });

        // 左侧布局
        HBox leftButtons = new HBox(10, groupAddButton, groupDeleteButton);
        VBox leftBox = new VBox(10, leftButtons, groupListView);
        leftBox.setPrefWidth(200);
        obsHostList = FXCollections.observableArrayList();
        return leftBox;
    }

    private VBox createHostListPane() {
        // 表格实现
        TableColumn<HostServerConfig, String> nameColumn = new TableColumn<>(Messages.get("host.column.name"));
        nameColumn.setCellValueFactory(cellData -> new SimpleStringProperty(cellData.getValue().getDisplayName()));

        TableColumn<HostServerConfig, String> ipColumn = new TableColumn<>("ip");
        ipColumn.setCellValueFactory(cellData -> new SimpleStringProperty(cellData.getValue().getIp()));

        TableColumn<HostServerConfig, String> usernameColumn = new TableColumn<>(Messages.get("host.column.username"));
        usernameColumn.setCellValueFactory(cellData -> new SimpleStringProperty(cellData.getValue().getUsername()));

        TableColumn<HostServerConfig, String> baseDirColumn = new TableColumn<>(Messages.get("host.column.baseDir"));
        baseDirColumn.setCellValueFactory(cellData -> new SimpleStringProperty(cellData.getValue().getBaseDir()));

        TableColumn<HostServerConfig, String> backupDirColumn = new TableColumn<>(Messages.get("host.column.backupDir"));
        backupDirColumn.setCellValueFactory(cellData -> new SimpleStringProperty(cellData.getValue().getBackupDir()));

        tableView.getColumns().setAll(nameColumn, ipColumn, usernameColumn, baseDirColumn, backupDirColumn);
        tableView.setItems(obsHostList);
        tableView.setOnMouseClicked(event -> {
            if (event.getClickCount() == 2) {
                popupHostPan(true);
            }
        });
        // 顶部新增和删除按钮
        Button addRightButton = new Button(Messages.get("common.add"));
        Button editHostButton = new Button(Messages.get("common.edit"));
        Button deleteRightButton = new Button(Messages.get("common.delete"));

        // 右侧按钮功能
        addRightButton.setOnAction(e -> popupHostPan(false));
        deleteRightButton.setOnAction(e -> deleteHost());
        editHostButton.setOnAction(e -> popupHostPan(true));

        // 右侧布局
        HBox rightButtons = new HBox(10, addRightButton, editHostButton, deleteRightButton);
        VBox rightBox = new VBox(10, rightButtons, tableView);
        rightBox.setPrefWidth(200);
        return rightBox;
    }

    private HBox createBottomPane(Stage primaryStage) {
        Button exportButton = new Button(Messages.get("common.export"));
        exportButton.setStyle("-fx-background-color: #4CAF50; -fx-text-fill: white;");
        exportButton.setOnAction(e -> hostImportExport.exportHosts());

        Button importButton = new Button(Messages.get("common.import"));
        importButton.setStyle("-fx-background-color: #2196F3; -fx-text-fill: white;");
        importButton.setOnAction(e -> hostImportExport.importHosts());

        Button closeButton = new Button(Messages.get("common.close"));
        closeButton.setOnAction(e -> primaryStage.close());

        HBox leftButtons = new HBox(10, exportButton, importButton);
        leftButtons.setAlignment(Pos.CENTER_LEFT);

        HBox rightButtons = new HBox(10, closeButton);
        rightButtons.setAlignment(Pos.CENTER_RIGHT);

        BorderPane bottomPane = new BorderPane();
        bottomPane.setLeft(leftButtons);
        bottomPane.setRight(rightButtons);
        bottomPane.setPadding(new Insets(10));

        HBox bottomBox = new HBox(bottomPane);
        bottomBox.setStyle("-fx-padding: 10;");
        HBox.setHgrow(bottomPane, javafx.scene.layout.Priority.ALWAYS);
        return bottomBox;
    }

    static void showAlert(Alert.AlertType type, String title, String message) {
        showAlert(null, type, title, message);
    }

    /**
     * 弹出提示；指定 owner 时提示框显示在该窗口之上（macOS 上模态子窗口会遮住无 owner 的提示框）
     */
    static void showAlert(Stage owner, Alert.AlertType type, String title, String message) {
        Alert alert = new Alert(type);
        if (owner != null) {
            alert.initOwner(owner);
        }
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }

    /**
     * 校验服务器表单（密码认证），返回第一条错误信息，全部通过返回 null
     */
    static String validateHost(String env, String ip, String port, String username, String password,
                               String baseDir, String backupDir) {
        return HostEditDialog.validateHost(env, ip, port, username, password, baseDir, backupDir);
    }

    public void popupAddHostGroupPan() {
        // 创建一个新的窗口（Stage）
        Stage addHostEnvStage = new Stage();

        // 设置窗口的标题
        addHostEnvStage.setTitle(Messages.get("host.group.addTitle"));

        // 设置窗口为模态窗口（阻塞主窗口的交互）
        addHostEnvStage.initModality(Modality.WINDOW_MODAL);
        addHostEnvStage.initOwner(settingsStage); // 设置父窗口为主窗口

        // 左侧布局
        TextField textField = new TextField();
        // 监听 Enter 键操作
        textField.setOnAction(event -> {
            String newEvnName = textField.getText();
            boolean notExists = true;
            for (String envName : this.leftItems) {
                if (envName.equals(newEvnName)) {
                    // 创建一个信息提示弹框
                    Alert alert = new Alert(Alert.AlertType.ERROR);
                    alert.setTitle(Messages.get("common.tip"));
                    alert.setHeaderText(Messages.get("host.group.exists"));
//                    alert.setContentText("分支已存在");
                    // 显示弹框
                    alert.showAndWait();
                    notExists = false;
                    break;
                }
            }
            if (notExists) {
                this.leftItems.add(newEvnName);
                groupListView.getSelectionModel().select(newEvnName);
                textField.clear(); // 可选：清空文本框
                addHostEnvStage.close();
            }
        });

        // 主布局
        BorderPane root = new BorderPane();
        root.setCenter(textField);

        // 设置场景
        Scene scene = new Scene(root, 400, 50);
        addHostEnvStage.setScene(scene);
        addHostEnvStage.show();

        // 创建场景并设置到窗口
        addHostEnvStage.setScene(scene);

        // 显示设置窗口
        addHostEnvStage.show();
    }

    public void popupHostPan(boolean isEdit) {
        HostServerConfig selectedHost = tableView.getSelectionModel().getSelectedItem();
        String title = groupListView.getSelectionModel().getSelectedItem();
        hostEditDialog.popupHostPan(isEdit, selectedHost, title, leftItems.isEmpty());
    }

    private void deleteHost() {
        ObservableList<HostServerConfig> selectedHosts = tableView.getSelectionModel().getSelectedItems();
        for (HostServerConfig host : selectedHosts) {
            multiEnvManager.deleteHost(host.getEnv(), host.getIp(), host.getUsername());
            // 同步删除该主机的钩子配置
            hookConfigStore.deleteHookConfig(host.getId());
        }
        refreshHost();
        fireHostChangedListener();
    }

    private void fireHostChangedListener() {
        EasyNoticeEventManager.fireEasyResultEvent(new EasyNoticeEvent(new EasyResult(EasyEventConstant.EASY_RESULT_HOST_REFRESH)));
    }

    private void refreshHost() {
        configRegistry.refresh();
        multiEnvManager.refresh();
        String selectedGroup = this.groupListView.getSelectionModel().getSelectedItem();
        if (selectedGroup != null) {
            MultiEnvHostServerConfig multiEnvHostServerConfig = configRegistry.getHostServerConfigMap().get(selectedGroup);
            if (multiEnvHostServerConfig == null) {
                obsHostList.clear();
            } else {
                obsHostList.setAll(multiEnvHostServerConfig.getHostServerConfigList());
            }

        }
    }

}
