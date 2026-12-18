package com.easy.deploy.ui.component.menu.host;

import com.easy.deploy.ui.theme.EasyTheme;

import com.easy.deploy.core.global.event.bean.EasyResult;
import com.easy.deploy.core.global.event.constant.EasyEventConstant;
import com.easy.deploy.core.global.event.manager.EasyNoticeEventManager;
import com.easy.deploy.core.global.event.notice.EasyNoticeEvent;
import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.easy.deploy.core.reader.beans.config.MultiEnvHostServerConfig;
import com.easy.deploy.core.reader.manager.MultiEnvManager;
import com.easy.deploy.core.reader.registry.ConfigRegistry;
import com.easy.deploy.core.ssh.HostKeyNegotiationException;
import com.easy.deploy.ui.component.common.EasyTableStyles;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.Separator;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class EasyHostSettingMenu {
    private static final Logger log = LoggerFactory.getLogger(EasyHostSettingMenu.class);
    private final Stage ownerStage;
    private final ConfigRegistry configRegistry;
    private final MultiEnvManager multiEnvManager;
    private final HostHookConfigStore hookConfigStore = new HostHookConfigStore();
    private final ObservableList<String> leftItems = FXCollections.observableArrayList();
    private final ObservableList<HostServerConfig> obsHostList = FXCollections.observableArrayList();
    private final List<HostServerConfig> currentHosts = new ArrayList<>();
    private final Map<String, TestResult> testResults = new java.util.HashMap<>();

    private record TestResult(TestState state, String message, HostKeyNegotiationException hostKeyError) {}

    private TestResult testResult(HostServerConfig host) {
        TestResult result = testResults.get(stableHostId(host));
        return result != null ? result : new TestResult(TestState.NOT_TESTED, Messages.get("host.test.notTested"), null);
    }

    /** 连接测试状态：仅来自用户主动测试，不表达持续在线状态 */
    private enum TestState {
        NOT_TESTED,
        TESTING,
        SUCCESS,
        FAILED
    }

    private ListView<String> groupListView;
    private TableView<HostServerConfig> tableView;
    private TextField searchField;
    private VBox detailsPane;
    private Label statusLabel;
    private Button useEnvironmentButton;
    private Button deleteEnvironmentButton;
    private Button addHostButton;
    private Button editHostButton;
    private Button deleteHostButton;
    private Stage settingsStage;
    private HostEditDialog hostEditDialog;
    private HostImportExport hostImportExport;
    private ScrollPane detailsScrollPane;
    private Button detailsToggleButton;
    private final javafx.beans.property.BooleanProperty detailsForced =
            new javafx.beans.property.SimpleBooleanProperty(false);
    private Label headerCountLabel;
    private Label browsingEnvironmentLabel;
    private Label deploymentEnvironmentLabel;
    private Label hostListTitle;
    private Label hostListCountLabel;
    private String pendingHostId;
    private final Map<String, HostConnectionTester.Handle> activeTests = new java.util.HashMap<>();
    private boolean refreshing;

    public EasyHostSettingMenu(Stage ownerStage, ConfigRegistry configRegistry, MultiEnvManager multiEnvManager) {
        this.ownerStage = ownerStage;
        this.configRegistry = configRegistry;
        this.multiEnvManager = multiEnvManager;
    }

    public EasyHostSettingMenu(Stage ownerStage) {
        this(ownerStage, com.easy.deploy.util.SpringContextUtil.getBean(ConfigRegistry.class),
                com.easy.deploy.util.SpringContextUtil.getBean(MultiEnvManager.class));
    }

    public void popupSettingMenu() {
        if (settingsStage != null && settingsStage.isShowing()) {
            settingsStage.toFront();
            return;
        }
        settingsStage = new Stage();
        settingsStage.setTitle(Messages.get("host.title"));
        settingsStage.initModality(Modality.WINDOW_MODAL);
        settingsStage.initOwner(ownerStage);
        settingsStage.initStyle(StageStyle.UNDECORATED);
        settingsStage.setMinWidth(900);
        settingsStage.setMinHeight(560);

        hostEditDialog = new HostEditDialog(ownerStage, settingsStage, multiEnvManager, hookConfigStore, this::onHostSaved);
        hostImportExport = new HostImportExport(settingsStage, configRegistry, multiEnvManager,
                leftItems, this::refreshHost, this::fireHostChangedListener);

        // 头部：标题 + 环境/服务器计数 + 关闭按钮
        Label titleLabel = new Label(Messages.get("host.title"));
        titleLabel.getStyleClass().add("section-header");
        headerCountLabel = new Label();
        headerCountLabel.getStyleClass().add("section-count");
        Button headerCloseButton = new Button();
        headerCloseButton.setGraphic(com.easy.deploy.ui.component.common.EasyIcons.close());

        headerCloseButton.getStyleClass().add("window-button");
        headerCloseButton.setAccessibleText(Messages.get("common.close"));
        headerCloseButton.setTooltip(new javafx.scene.control.Tooltip(Messages.get("common.close")));
        headerCloseButton.setOnAction(event -> settingsStage.close());
        Region headerSpacer = new Region();
        HBox.setHgrow(headerSpacer, Priority.ALWAYS);
        HBox header = new HBox(10, titleLabel, headerCountLabel, headerSpacer, headerCloseButton);
        header.setAlignment(Pos.CENTER_LEFT);
        header.getStyleClass().add("dialog-header");

        BorderPane root = new BorderPane();
        root.getStyleClass().add("dialog-root");
        com.easy.deploy.ui.component.common.WindowChrome.enableDrag(settingsStage, header);
        root.setTop(header);
        root.setLeft(createGroupPane());
        root.setCenter(createHostListPane());
        root.setRight(createDetailsPane());
        root.setBottom(createBottomPane());
        BorderPane.setMargin(root.getLeft(), new Insets(12, 6, 12, 16));
        BorderPane.setMargin(root.getCenter(), new Insets(12, 6, 12, 6));
        BorderPane.setMargin(root.getRight(), new Insets(12, 16, 12, 6));

        refreshHost();
        MultiEnvHostServerConfig currentEnv = multiEnvManager.getCurrentEnv();
        if (currentEnv != null && leftItems.contains(currentEnv.getEnv())) {
            groupListView.getSelectionModel().select(currentEnv.getEnv());
        } else if (!leftItems.isEmpty()) {
            groupListView.getSelectionModel().select(0);
        }
        renderHosts();

        // 窄窗口（<1040px）时详情默认隐藏为按需侧栏，通过切换按钮展开
        detailsScrollPane.visibleProperty().bind(
                settingsStage.widthProperty().greaterThanOrEqualTo(1040).or(detailsForced));
        detailsScrollPane.managedProperty().bind(detailsScrollPane.visibleProperty());
        detailsToggleButton.visibleProperty().bind(
                settingsStage.widthProperty().lessThan(1040));
        detailsToggleButton.managedProperty().bind(detailsToggleButton.visibleProperty());

        Scene scene = EasyTheme.apply(new Scene(
                com.easy.deploy.ui.component.common.WindowChrome.createShadowShell(root),
                Math.min(1144, ownerStage.getWidth()), Math.min(704, ownerStage.getHeight())));
        scene.setFill(javafx.scene.paint.Color.TRANSPARENT);
        settingsStage.setScene(scene);
        settingsStage.show();
    }

    private VBox createGroupPane() {
        Label title = new Label(Messages.get("host.group.title"));
        title.getStyleClass().add("section-header");
        HBox titleRow = new HBox(title);
        titleRow.setPadding(new Insets(4, 16, 8, 16));
        Button groupAddButton = new Button(Messages.get("host.group.add"));
        groupAddButton.getStyleClass().add(EasyTheme.BTN_SECONDARY);
        groupAddButton.setMaxWidth(Double.MAX_VALUE);
        groupAddButton.setOnAction(event -> popupAddHostGroupPan());
        VBox.setMargin(groupAddButton, new Insets(0, 16, 12, 16));

        groupListView = new ListView<>(leftItems);
        groupListView.getStyleClass().add("environment-list");
        groupListView.getSelectionModel().setSelectionMode(SelectionMode.SINGLE);
        groupListView.setCellFactory(list -> new ListCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setGraphic(null);
                    return;
                }
                MultiEnvHostServerConfig config = configRegistry.getHostServerConfigMap().get(item);
                int count = config == null || config.getHostServerConfigList() == null
                        ? 0 : config.getHostServerConfigList().size();
                Label name = new Label(item);
                Region spacer = new Region();
                HBox.setHgrow(spacer, Priority.ALWAYS);
                Label countLabel = new Label(String.valueOf(count));
                countLabel.getStyleClass().add("section-count");
                HBox content = new HBox(8, name, spacer);
                content.setAlignment(Pos.CENTER_LEFT);
                if (isCurrentEnvironment(item)) {
                    Label currentTag = new Label(Messages.get("host.group.currentTag"));
                    currentTag.getStyleClass().addAll("tag", "neutral");
                    content.getChildren().add(currentTag);
                }
                content.getChildren().add(countLabel);
                setText(null);
                setGraphic(content);
            }
        });
        groupListView.getSelectionModel().selectedItemProperty().addListener((obs, oldValue, newValue) -> {
            if (!refreshing) {
                renderHosts();
            }
        });
        groupListView.setPlaceholder(new Label(Messages.get("host.group.empty")));
        groupListView.setPrefHeight(230);
        groupListView.setMinHeight(230);
        groupListView.setMaxHeight(230);
        VBox.setVgrow(groupListView, Priority.NEVER);

        browsingEnvironmentLabel = new Label();
        deploymentEnvironmentLabel = new Label();
        Label browsingCaption = new Label(Messages.get("host.group.browsing"));
        browsingCaption.getStyleClass().add("field-hint");
        Label deploymentCaption = new Label(Messages.get("host.group.deploying"));
        deploymentCaption.getStyleClass().add("field-hint");
        GridPane environmentState = new GridPane();
        environmentState.setHgap(12);
        environmentState.setVgap(8);
        environmentState.add(browsingCaption, 0, 0);
        environmentState.add(browsingEnvironmentLabel, 1, 0);
        environmentState.add(deploymentCaption, 0, 1);
        environmentState.add(deploymentEnvironmentLabel, 1, 1);
        environmentState.setPadding(new Insets(12, 16, 8, 16));
        environmentState.setStyle("-fx-border-color: -ed-border transparent transparent transparent; -fx-border-width: 1px;");

        useEnvironmentButton = new Button();
        useEnvironmentButton.getStyleClass().add(EasyTheme.BTN_PRIMARY);
        useEnvironmentButton.setDefaultButton(false);
        useEnvironmentButton.setMaxWidth(Double.MAX_VALUE);
        useEnvironmentButton.setOnAction(event -> useSelectedEnvironment());
        VBox.setMargin(useEnvironmentButton, new Insets(0, 16, 4, 16));
        deleteEnvironmentButton = new Button(Messages.get("host.group.delete"));
        deleteEnvironmentButton.getStyleClass().add("danger-link");
        deleteEnvironmentButton.setGraphic(com.easy.deploy.ui.component.common.EasyIcons.trash());

        deleteEnvironmentButton.setOnAction(event -> deleteSelectedGroup());
        VBox.setMargin(deleteEnvironmentButton, new Insets(0, 16, 4, 16));
        Label note = new Label(Messages.get("host.group.browseNote"));
        note.getStyleClass().add("field-hint");
        note.setWrapText(true);
        Region groupSpacer = new Region();
        VBox.setVgrow(groupSpacer, Priority.ALWAYS);
        VBox.setMargin(note, new Insets(0, 16, 12, 16));

        VBox pane = new VBox(8, titleRow, groupAddButton, groupListView, environmentState,
                useEnvironmentButton, deleteEnvironmentButton, groupSpacer, note);
        pane.getStyleClass().add("card");
        pane.setPrefWidth(192);
        pane.setMinWidth(192);
        pane.setMaxWidth(192);
        return pane;
    }

    private VBox createHostListPane() {
        hostListTitle = new Label();
        hostListTitle.getStyleClass().add("section-header");
        Label browsingTag = new Label(Messages.get("host.list.browsing"));
        browsingTag.getStyleClass().addAll("tag", "neutral");
        addHostButton = new Button(Messages.get("host.add"));
        addHostButton.getStyleClass().add(EasyTheme.BTN_PRIMARY);
        addHostButton.setOnAction(event -> popupHostPan(false));
        detailsToggleButton = new Button(Messages.get("host.details.toggle"));
        detailsToggleButton.setOnAction(event -> detailsForced.set(!detailsForced.get()));
        Region headerSpacer = new Region();
        HBox.setHgrow(headerSpacer, Priority.ALWAYS);
        HBox header = new HBox(10, hostListTitle, browsingTag, headerSpacer, detailsToggleButton, addHostButton);
        header.setAlignment(Pos.CENTER_LEFT);
        header.getStyleClass().add("card-header-with-field");

        searchField = new TextField();
        searchField.setPromptText(Messages.get("host.search.prompt"));
        searchField.textProperty().addListener((obs, oldValue, newValue) -> renderHosts());
        VBox.setMargin(searchField, new Insets(0, 16, 12, 16));

        tableView = new TableView<>();
        tableView.getStyleClass().add("host-table");
        tableView.setItems(obsHostList);
        tableView.setRowFactory(EasyTableStyles.createHoverRowFactory());
        EasyTableStyles.fitScrollableColumns(tableView);
        TableColumn<HostServerConfig, String> nameColumn = new TableColumn<>(Messages.get("host.column.name"));
        nameColumn.setMinWidth(110);
        nameColumn.setCellValueFactory(cellData -> new SimpleStringProperty(displayName(cellData.getValue())));
        nameColumn.setPrefWidth(160);
        TableColumn<HostServerConfig, String> addressColumn = new TableColumn<>(Messages.get("main.serverAddress"));
        addressColumn.setMinWidth(128);
        addressColumn.setCellValueFactory(cellData -> new SimpleStringProperty(address(cellData.getValue())));
        addressColumn.setPrefWidth(150);
        addressColumn.setCellFactory(EasyTableStyles.createEllipsisCellFactory(true));
        TableColumn<HostServerConfig, String> channelColumn = new TableColumn<>(Messages.get("host.column.channel"));
        channelColumn.setMinWidth(70);
        channelColumn.setCellValueFactory(cellData -> new SimpleStringProperty(cellData.getValue().isAgentChannel() ? "Agent" : "SFTP"));
        channelColumn.setPrefWidth(70);
        TableColumn<HostServerConfig, String> statusColumn = new TableColumn<>(Messages.get("host.column.status"));
        statusColumn.setMinWidth(112);
        statusColumn.setCellValueFactory(cellData -> new SimpleStringProperty(
                testResult(cellData.getValue()).message()));
        statusColumn.setPrefWidth(128);
        statusColumn.setCellFactory(column -> new javafx.scene.control.TableCell<>() {
            @Override
            protected void updateItem(String text, boolean empty) {
                super.updateItem(text, empty);
                getStyleClass().removeAll("cell-test-success", "cell-test-failed", "cell-test-testing");
                if (empty || text == null) {
                    setText(null);
                    return;
                }
                HostServerConfig host = getTableView().getItems().get(getIndex());
                TestState state = testResult(host).state();
                String glyph = switch (state) {
                    case SUCCESS -> "✓ ";
                    case FAILED -> "✗ ";
                    case TESTING -> "◌ ";
                    default -> "· ";
                };
                switch (state) {
                    case SUCCESS -> getStyleClass().add("cell-test-success");
                    case FAILED -> getStyleClass().add("cell-test-failed");
                    case TESTING -> getStyleClass().add("cell-test-testing");
                    default -> { }
                }
                setText(glyph + text);
            }
        });
        tableView.getColumns().setAll(nameColumn, addressColumn, channelColumn, statusColumn);
        tableView.getSelectionModel().selectedItemProperty().addListener((obs, oldValue, newValue) -> updateSelectionState());
        tableView.setOnMouseClicked(event -> {
            if (event.getClickCount() == 2 && tableView.getSelectionModel().getSelectedItem() != null) {
                popupHostPan(true);
            }
        });
        tableView.setPrefHeight(304);
        tableView.setMinHeight(160);
        VBox.setVgrow(tableView, Priority.NEVER);
        hostListCountLabel = new Label();
        hostListCountLabel.getStyleClass().add("field-hint");
        HBox footer = new HBox(hostListCountLabel);
        footer.setAlignment(Pos.CENTER_LEFT);
        footer.getStyleClass().add("card-footer");
        Label filterNote = new Label(Messages.get("host.list.filterNote"));
        filterNote.getStyleClass().add("field-hint");
        Region listSpacer = new Region();
        VBox.setVgrow(listSpacer, Priority.ALWAYS);
        VBox.setMargin(filterNote, new Insets(0, 16, 12, 16));
        VBox pane = new VBox(header, searchField, tableView, footer, listSpacer, filterNote);
        pane.getStyleClass().add("card");
        return pane;
    }

    private ScrollPane createDetailsPane() {
        detailsPane = new VBox(10);
        detailsPane.setPadding(new Insets(16));
        detailsScrollPane = new ScrollPane(detailsPane);
        detailsScrollPane.getStyleClass().addAll("card", "details-scroll");
        detailsScrollPane.setFitToWidth(true);
        detailsScrollPane.setPrefWidth(364);
        detailsScrollPane.setMinWidth(320);
        detailsScrollPane.setMaxWidth(364);
        detailsPane.minHeightProperty().bind(detailsScrollPane.heightProperty().subtract(2));
        updateDetails(null);
        return detailsScrollPane;
    }

    private HBox createBottomPane() {
        Button exportButton = new Button(Messages.get("common.export"));
        exportButton.setOnAction(event -> hostImportExport.exportHosts());
        Button importButton = new Button(Messages.get("common.import"));
        importButton.setOnAction(event -> hostImportExport.importHosts());
        statusLabel = new Label();
        statusLabel.getStyleClass().add("field-hint");
        statusLabel.setWrapText(true);
        Label importNote = new Label(Messages.get("host.footer.importNote"));
        importNote.getStyleClass().add("field-hint");
        Region bottomSpacer = new Region();
        HBox.setHgrow(bottomSpacer, Priority.ALWAYS);
        Button closeButton = new Button(Messages.get("common.close"));
        closeButton.getStyleClass().add(EasyTheme.BTN_SECONDARY);
        closeButton.setCancelButton(true);
        closeButton.setOnAction(event -> settingsStage.close());
        HBox bottom = new HBox(12, importButton, exportButton, statusLabel, bottomSpacer, importNote, closeButton);
        bottom.setAlignment(Pos.CENTER_LEFT);
        bottom.getStyleClass().add("dialog-footer");
        return bottom;
    }

    private void renderHosts() {
        if (tableView == null) {
            return;
        }
        String selectedGroup = groupListView.getSelectionModel().getSelectedItem();
        MultiEnvHostServerConfig config = configRegistry.getHostServerConfigMap().get(selectedGroup);
        currentHosts.clear();
        if (config != null && config.getHostServerConfigList() != null) {
            currentHosts.addAll(config.getHostServerConfigList());
        }
        String query = searchField.getText() == null ? "" : searchField.getText().trim().toLowerCase();
        List<HostServerConfig> filtered = currentHosts.stream()
                .filter(host -> query.isEmpty() || (displayName(host) + ' ' + address(host) + ' ' + host.getUsername())
                        .toLowerCase().contains(query))
                .toList();
        obsHostList.setAll(filtered);
        if (pendingHostId != null) {
            filtered.stream().filter(host -> stableHostId(host).equals(pendingHostId)).findFirst()
                    .ifPresent(host -> tableView.getSelectionModel().select(host));
            pendingHostId = null;
        } else if (!filtered.isEmpty() && !filtered.contains(tableView.getSelectionModel().getSelectedItem())) {
            tableView.getSelectionModel().select(0);
        }
        if (!query.isEmpty() && filtered.isEmpty()) {
            tableView.setPlaceholder(new Label(Messages.get("host.search.empty", query)));
        } else {
            tableView.setPlaceholder(new Label(Messages.get("host.list.empty")));
        }
        groupListView.refresh();
        if (hostListTitle != null) {
            hostListTitle.setText(Messages.get("host.list.environmentTitle",
                    selectedGroup == null ? "-" : selectedGroup));
        }
        if (hostListCountLabel != null) {
            hostListCountLabel.setText(Messages.get("host.list.footer", filtered.size()));
        }
        updateSelectionState();
    }

    private void updateSelectionState() {
        HostServerConfig selected = tableView.getSelectionModel().getSelectedItem();
        boolean hasSelection = selected != null;
        boolean hasEnvironment = groupListView.getSelectionModel().getSelectedItem() != null;
        addHostButton.setDisable(!hasEnvironment);
        if (editHostButton != null) {
            editHostButton.setDisable(!hasSelection);
        }
        if (deleteHostButton != null) {
            deleteHostButton.setDisable(!hasSelection);
        }
        String selectedEnvironment = groupListView.getSelectionModel().getSelectedItem();
        useEnvironmentButton.setDisable(!hasEnvironment || isCurrentEnvironment(selectedEnvironment));
        useEnvironmentButton.setText(Messages.get("host.group.useNamed",
                selectedEnvironment == null ? "-" : selectedEnvironment));
        deleteEnvironmentButton.setDisable(!hasEnvironment);
        if (browsingEnvironmentLabel != null) {
            browsingEnvironmentLabel.setText(selectedEnvironment == null ? "-" : selectedEnvironment);
        }
        if (deploymentEnvironmentLabel != null) {
            MultiEnvHostServerConfig current = multiEnvManager.getCurrentEnv();
            deploymentEnvironmentLabel.setText(current == null ? "-" : current.getEnv());
        }
        updateDetails(selected);
    }

    private void updateDetails(HostServerConfig host) {
        detailsPane.getChildren().clear();
        if (host == null) {
            Label title = new Label(Messages.get("host.details.title"));
            title.getStyleClass().add("section-header");
            Label hint = new Label(Messages.get("host.details.empty"));
            hint.setWrapText(true);
            hint.getStyleClass().add("field-hint");
            detailsPane.getChildren().addAll(title, hint);
            return;
        }
        // 标题 + 通道标签
        Label title = new Label(displayName(host));
        title.getStyleClass().add("section-header");
        title.setWrapText(true);
        Label channelTag = new Label(host.isAgentChannel() ? "Agent" : "SFTP");
        channelTag.getStyleClass().addAll("tag", "info");
        Region titleSpacer = new Region();
        HBox.setHgrow(titleSpacer, Priority.ALWAYS);
        HBox titleRow = new HBox(8, title, titleSpacer, channelTag);
        titleRow.setAlignment(Pos.CENTER_LEFT);
        Label addressLabel = new Label(address(host));
        addressLabel.getStyleClass().addAll("mono", "field-hint");
        detailsPane.getChildren().addAll(titleRow, addressLabel);

        // 操作按钮：编辑（主） / 测试连接（次） / 复制为新（次）
        editHostButton = new Button(Messages.get("host.editServer"));
        editHostButton.getStyleClass().add(EasyTheme.BTN_PRIMARY);
        editHostButton.setPrefWidth(104);
        editHostButton.setOnAction(event -> popupHostPan(true));
        TestResult test = testResult(host);
        Button testHostButton = new Button(Messages.get("host.testConnection"));
        testHostButton.setDisable(test.state() == TestState.TESTING);
        testHostButton.getStyleClass().add(EasyTheme.BTN_SECONDARY);
        testHostButton.setPrefWidth(96);
        testHostButton.setOnAction(event -> testSelectedHost());
        deleteHostButton = new Button(Messages.get("host.delete.confirm"));
        Button copyButton = new Button(Messages.get("host.copyAsNew"));
        copyButton.getStyleClass().add(EasyTheme.BTN_SECONDARY);
        copyButton.setPrefWidth(88);
        copyButton.setOnAction(event -> hostEditDialog.popupCopyPan(tableView.getSelectionModel().getSelectedItem(),
                groupListView.getSelectionModel().getSelectedItem()));
        HBox actions = new HBox(8, editHostButton, testHostButton, copyButton);
        Separator actionSeparator = new Separator();
        VBox.setMargin(actionSeparator, new Insets(6, 0, 6, 0));
        detailsPane.getChildren().add(actions);
        HostKeyNegotiationException failure = test.hostKeyError();
        if (failure != null) {
            // Keep the recovery actions next to the test button even on a short screen.
            detailsPane.getChildren().addAll(testStatusBox(test), HostKeyHelp.actions(settingsStage, failure,
                    () -> hostEditDialog.openSshSettings(host, failure.isJumpHost())));
            detailsScrollPane.setVvalue(detailsScrollPane.getVmin());
        }
        detailsPane.getChildren().add(actionSeparator);

        // 连接区块
        Label connectionSection = new Label(Messages.get("host.details.connection"));
        connectionSection.getStyleClass().add("form-section");
        GridPane connectionGrid = new GridPane();
        connectionGrid.setHgap(8);
        connectionGrid.setVgap(8);
        int row = 0;
        row = addDetail(connectionGrid, row, Messages.get("host.column.username"), host.getUsername());
        String authText = host.isKeyAuth()
                ? Messages.get("host.form.authKey") + " " + (host.getPrivateKeyPath() == null ? ""
                        : new java.io.File(host.getPrivateKeyPath()).getName())
                : Messages.get("host.form.authPassword");
        row = addDetail(connectionGrid, row, Messages.get("host.form.authType"), authText);
        if (!host.isAgentChannel() && host.isAllowLegacyRsaHostKey()) {
            row = addDetail(connectionGrid, row, Messages.get("host.ssh.target"), Messages.get("host.ssh.legacy"));
        }
        if (host.hasJumpConfig()) {
            row = addDetail(connectionGrid, row, Messages.get("host.form.jumpHost"), host.getJumpHost() + ":" + host.getJumpPort());
            if (host.isJumpAllowLegacyRsaHostKey()) {
                addDetail(connectionGrid, row, Messages.get("host.ssh.jump"), Messages.get("host.ssh.legacy"));
            }
        }
        Separator connectionSeparator = new Separator();
        VBox.setMargin(connectionSeparator, new Insets(6, 0, 6, 0));
        detailsPane.getChildren().addAll(connectionSection, connectionGrid, connectionSeparator);

        // 部署区块
        Label deploySection = new Label(Messages.get("host.details.deploy"));
        deploySection.getStyleClass().add("form-section");
        GridPane deployGrid = new GridPane();
        deployGrid.setHgap(8);
        deployGrid.setVgap(8);
        int deployRow = 0;
        deployRow = addDetail(deployGrid, deployRow, Messages.get("host.column.baseDir"), host.getBaseDir());
        deployRow = addDetail(deployGrid, deployRow, Messages.get("host.column.backupDir"), host.getBackupDir());
        com.easy.deploy.core.reader.beans.config.EasyHostHookConfig hookConfig =
                hookConfigStore.loadHookConfig(host.getId());
        boolean incremental = hookConfig == null || hookConfig.isIncrementalSyncEnabled();
        addDetail(deployGrid, deployRow, Messages.get("host.form.incrementalSync"),
                Messages.get(incremental ? "host.details.incrementalOn" : "host.details.incrementalOff"));
        detailsPane.getChildren().addAll(deploySection, deployGrid);
        Region detailSpacer = new Region();
        VBox.setVgrow(detailSpacer, Priority.ALWAYS);
        detailsPane.getChildren().add(detailSpacer);

        if (failure == null) {
            detailsPane.getChildren().add(testStatusBox(test));
        }

        // 删除服务器（危险文字按钮） + 不影响远程文件说明
        deleteHostButton.getStyleClass().add("danger-link");
        deleteHostButton.setGraphic(com.easy.deploy.ui.component.common.EasyIcons.trash());

        deleteHostButton.setOnAction(event -> deleteHost());
        Label safeNote = new Label(Messages.get("host.delete.safeNote"));
        safeNote.getStyleClass().add("field-hint");
        Region deleteSpacer = new Region();
        HBox.setHgrow(deleteSpacer, Priority.ALWAYS);
        HBox deleteRow = new HBox(8, deleteHostButton, deleteSpacer, safeNote);
        deleteRow.setAlignment(Pos.CENTER_LEFT);
        detailsPane.getChildren().add(deleteRow);
    }

    private Label testStatusBox(TestResult test) {
        Label statusBox = new Label(test.message() + "\n" + Messages.get("host.details.statusNote"));
        statusBox.setWrapText(true);
        statusBox.setMaxWidth(Double.MAX_VALUE);
        String boxStyle = switch (test.state()) {
            case SUCCESS -> "success";
            case FAILED -> "error";
            case TESTING -> "info";
            case NOT_TESTED -> "neutral";
        };
        statusBox.getStyleClass().addAll("status-box", boxStyle);
        return statusBox;
    }

    private int addDetail(GridPane grid, int row, String labelText, String value) {
        Label label = new Label(labelText);
        label.getStyleClass().add("field-hint");
        label.setMinHeight(24);
        Label valueLabel = new Label(value == null || value.isBlank() ? "—" : value);
        valueLabel.setWrapText(true);
        valueLabel.setMinHeight(24);
        valueLabel.setMaxWidth(170);
        grid.add(label, 0, row);
        grid.add(valueLabel, 1, row);
        return row + 1;
    }

    public void popupAddHostGroupPan() {
        Stage dialog = new Stage();
        dialog.setTitle(Messages.get("host.group.addTitle"));
        dialog.initModality(Modality.WINDOW_MODAL);
        dialog.initOwner(settingsStage);
        dialog.setResizable(false);

        Label nameLabel = new Label(Messages.get("host.group.name"));
        TextField nameField = new TextField();
        nameField.setPromptText(Messages.get("host.group.namePrompt"));
        Label errorLabel = new Label();
        errorLabel.setStyle("-fx-text-fill: #bd0c0c;");
        Button createButton = new Button(Messages.get("host.group.create"));
        createButton.setDefaultButton(true);
        createButton.disableProperty().bind(nameField.textProperty().isEmpty());
        Button cancelButton = new Button(Messages.get("common.cancel"));
        cancelButton.setCancelButton(true);
        cancelButton.setOnAction(event -> dialog.close());
        createButton.setOnAction(event -> {
            String env = nameField.getText() == null ? "" : nameField.getText().trim();
            if (env.isEmpty()) {
                errorLabel.setText(Messages.get("host.group.nameRequired"));
                return;
            }
            if (leftItems.stream().anyMatch(item -> item.equalsIgnoreCase(env))) {
                errorLabel.setText(Messages.get("host.group.existsNamed", env));
                return;
            }
            try {
                multiEnvManager.addEnv(env);
                dialog.close();
                refreshHost();
                groupListView.getSelectionModel().select(env);
                fireHostChangedListener();
                popupHostPan(false);
            } catch (Exception e) {
                errorLabel.setText(Messages.get("host.group.createFailed", e.getMessage()));
            }
        });
        HBox buttons = new HBox(8, cancelButton, createButton);
        buttons.setAlignment(Pos.CENTER_RIGHT);
        VBox content = new VBox(10, nameLabel, nameField, errorLabel, buttons);
        content.setPadding(new Insets(20));
        com.easy.deploy.ui.component.common.WindowChrome.installWithHeader(dialog, content, 380, 180);
        dialog.showAndWait();
    }

    public void popupHostPan(boolean isEdit) {
        HostServerConfig selectedHost = tableView.getSelectionModel().getSelectedItem();
        String title = groupListView.getSelectionModel().getSelectedItem();
        hostEditDialog.popupHostPan(isEdit, selectedHost, title, leftItems.isEmpty());
    }

    private void onHostSaved(int hostId) {
        pendingHostId = "id:" + hostId;
        clearTestResult(pendingHostId);
        refreshHost();
        fireHostChangedListener();
        statusLabel.setText(Messages.get("host.save.success"));
    }

    private void useSelectedEnvironment() {
        String env = groupListView.getSelectionModel().getSelectedItem();
        if (env == null) {
            return;
        }
        try {
            multiEnvManager.switchTo(env);
            groupListView.refresh();
            updateSelectionState();
            fireHostChangedListener();
            statusLabel.setText(Messages.get("host.group.activated", env));
        } catch (Exception e) {
            showAlert(settingsStage, Alert.AlertType.ERROR, Messages.get("common.error"),
                    Messages.get("main.environmentSwitchFailed", env, e.getMessage()));
        }
    }

    private void deleteSelectedGroup() {
        String env = groupListView.getSelectionModel().getSelectedItem();
        if (env == null) {
            return;
        }
        MultiEnvHostServerConfig config = configRegistry.getHostServerConfigMap().get(env);
        int count = config == null || config.getHostServerConfigList() == null ? 0 : config.getHostServerConfigList().size();
        String message = count == 0 ? Messages.get("host.group.deleteEmptyMessage", env)
                : Messages.get("host.group.deleteMessage", env, count);
        if (!confirm(Messages.get("host.group.deleteTitle"), message, Messages.get("host.group.delete"))) {
            return;
        }
        try {
            multiEnvManager.deleteEnv(env);
            refreshHost();
            if (!leftItems.isEmpty()) {
                groupListView.getSelectionModel().select(0);
            }
            renderHosts();
            fireHostChangedListener();
            statusLabel.setText(Messages.get("host.group.deleted", env));
        } catch (Exception e) {
            refreshHost();
            showAlert(settingsStage, Alert.AlertType.ERROR, Messages.get("common.error"),
                    Messages.get("host.group.deleteFailed", env, e.getMessage()));
        }
    }

    private void deleteHost() {
        HostServerConfig host = tableView.getSelectionModel().getSelectedItem();
        if (host == null) {
            return;
        }
        String name = displayName(host);
        if (!confirm(Messages.get("host.delete.title"), Messages.get("host.delete.message", name, address(host)),
                Messages.get("host.delete.confirm"))) {
            return;
        }
        try {
            multiEnvManager.deleteHost(String.valueOf(host.getId()));
            hookConfigStore.deleteHookConfig(host.getId());
            clearTestResult(stableHostId(host));
            refreshHost();
            fireHostChangedListener();
            statusLabel.setText(Messages.get("host.delete.deleted", name));
        } catch (Exception e) {
            refreshHost();
            showAlert(settingsStage, Alert.AlertType.ERROR, Messages.get("common.error"),
                    Messages.get("host.delete.failed", name, e.getMessage()));
        }
    }

    private void clearTestResult(String hostId) {
        HostConnectionTester.Handle active = activeTests.remove(hostId);
        if (active != null) active.cancel();
        testResults.remove(hostId);
    }

    private void testSelectedHost() {
        HostServerConfig host = tableView.getSelectionModel().getSelectedItem();
        if (host == null) {
            return;
        }
        String hostId = stableHostId(host);
        clearTestResult(hostId);
        TestResult pending = new TestResult(TestState.TESTING, Messages.get("host.test.testing"), null);
        testResults.put(hostId, pending);
        statusLabel.setText("");
        tableView.refresh();
        updateSelectionState();
        activeTests.put(hostId, HostConnectionTester.test(host, error -> {
            if (testResults.get(hostId) != pending) return;
            activeTests.remove(hostId);
            String result = error == null ? Messages.get("host.test.successAt", java.time.LocalTime.now()
                    .withNano(0).format(java.time.format.DateTimeFormatter.ISO_LOCAL_TIME))
                    : Messages.get("host.test.failedInline", error.message());
            testResults.put(hostId, new TestResult(error == null ? TestState.SUCCESS : TestState.FAILED,
                    result, error == null ? null : error.hostKeyError()));
            tableView.refresh();
            updateSelectionState();
            if (error != null && (error.hostKeyError() == null || !detailsScrollPane.isVisible())) {
                statusLabel.setText(result);
            }
        }));
    }

    private boolean confirm(String title, String message, String confirmText) {
        return com.easy.deploy.ui.component.common.EasyConfirmDialog.confirmDanger(
                settingsStage, title, message, Messages.get("host.confirm.impactHint"), confirmText);
    }

    private boolean isCurrentEnvironment(String env) {
        return env != null && multiEnvManager.getCurrentEnv() != null && env.equals(multiEnvManager.getCurrentEnv().getEnv());
    }

    private void fireHostChangedListener() {
        EasyNoticeEventManager.fireEasyResultEvent(new EasyNoticeEvent(new EasyResult(EasyEventConstant.EASY_RESULT_HOST_REFRESH)));
    }

    private void refreshHost() {
        if (groupListView == null) {
            return;
        }
        refreshing = true;
        try {
            String selectedGroup = groupListView.getSelectionModel().getSelectedItem();
            String selectedHostId = pendingHostId != null ? pendingHostId
                    : tableView.getSelectionModel().getSelectedItem() == null ? null
                    : stableHostId(tableView.getSelectionModel().getSelectedItem());
            configRegistry.refresh();
            multiEnvManager.refresh();
            leftItems.setAll(configRegistry.getHostServerConfigMap().keySet());
            if (selectedGroup != null && leftItems.contains(selectedGroup)) {
                groupListView.getSelectionModel().select(selectedGroup);
            } else if (!leftItems.isEmpty()) {
                groupListView.getSelectionModel().select(0);
            } else {
                groupListView.getSelectionModel().clearSelection();
            }
            pendingHostId = selectedHostId;
        } finally {
            refreshing = false;
        }
        // 头部计数：N 个环境 · N 台服务器
        int hostCount = configRegistry.getHostServerConfigMap().values().stream()
                .mapToInt(config -> config.getHostServerConfigList() == null ? 0
                        : config.getHostServerConfigList().size())
                .sum();
        headerCountLabel.setText(Messages.get("host.header.count", leftItems.size(), hostCount));
        renderHosts();
    }

    static String displayName(HostServerConfig host) {
        return host.getDisplayName() == null || host.getDisplayName().isBlank()
                ? host.getUsername() + '@' + address(host) : host.getDisplayName();
    }

    static String address(HostServerConfig host) {
        return host.getIp() + ':' + host.getPort();
    }

    static String stableHostId(HostServerConfig host) {
        return host.getId() > 0 ? "id:" + host.getId()
                : "config:" + host.getEnv() + ':' + host.getIp() + ':' + host.getPort() + ':' + host.getUsername();
    }

    static void showAlert(Alert.AlertType type, String title, String message) {
        showAlert(null, type, title, message);
    }

    static void showAlert(Stage owner, Alert.AlertType type, String title, String message) {
        Alert alert = com.easy.deploy.ui.component.common.EasyAlert.create(type);
        if (owner != null) {
            alert.initOwner(owner);
        }
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }

    static String validateHost(String env, String ip, String port, String username, String password,
                               String baseDir, String backupDir) {
        return HostEditDialog.validateHost(env, ip, port, username, password, baseDir, backupDir);
    }
}
