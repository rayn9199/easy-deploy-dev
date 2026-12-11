package com.easy.deploy.ui.component.menu.host;

import com.easy.deploy.core.global.event.bean.EasyResult;
import com.easy.deploy.core.global.event.constant.EasyEventConstant;
import com.easy.deploy.core.global.event.manager.EasyNoticeEventManager;
import com.easy.deploy.core.global.event.notice.EasyNoticeEvent;
import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.easy.deploy.core.reader.beans.config.MultiEnvHostServerConfig;
import com.easy.deploy.core.reader.manager.MultiEnvManager;
import com.easy.deploy.core.reader.registry.ConfigRegistry;
import com.easy.deploy.ui.component.common.EasyTableStyles;
import com.easy.deploy.ui.component.common.UiStyles;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.SplitPane;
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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public class EasyHostSettingMenu {
    private static final Logger log = LoggerFactory.getLogger(EasyHostSettingMenu.class);
    private final Stage ownerStage;
    private final ConfigRegistry configRegistry;
    private final MultiEnvManager multiEnvManager;
    private final HostHookConfigStore hookConfigStore = new HostHookConfigStore();
    private final ObservableList<String> leftItems = FXCollections.observableArrayList();
    private final ObservableList<HostServerConfig> obsHostList = FXCollections.observableArrayList();
    private final List<HostServerConfig> currentHosts = new ArrayList<>();
    private final Map<String, String> connectionStatuses = new java.util.HashMap<>();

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
    private Button testHostButton;
    private Stage settingsStage;
    private HostEditDialog hostEditDialog;
    private HostImportExport hostImportExport;
    private String pendingHostId;
    private String testingHostId;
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
        settingsStage.setMinWidth(900);
        settingsStage.setMinHeight(560);

        hostEditDialog = new HostEditDialog(ownerStage, settingsStage, multiEnvManager, hookConfigStore, this::onHostSaved);
        hostImportExport = new HostImportExport(settingsStage, configRegistry, multiEnvManager,
                leftItems, this::refreshHost, this::fireHostChangedListener);

        BorderPane root = new BorderPane();
        SplitPane splitPane = new SplitPane(createGroupPane(), createHostListPane(), createDetailsPane());
        splitPane.setDividerPositions(0.18, 0.68);
        splitPane.setPadding(new Insets(UiStyles.CONTENT_INSET));
        root.setCenter(splitPane);
        root.setBottom(createBottomPane(splitPane));

        refreshHost();
        MultiEnvHostServerConfig currentEnv = multiEnvManager.getCurrentEnv();
        if (currentEnv != null && leftItems.contains(currentEnv.getEnv())) {
            groupListView.getSelectionModel().select(currentEnv.getEnv());
        } else if (!leftItems.isEmpty()) {
            groupListView.getSelectionModel().select(0);
        }
        renderHosts();

        settingsStage.setScene(new Scene(root, 1120, 680));
        UiStyles.apply(settingsStage.getScene());
        settingsStage.show();
    }

    private VBox createGroupPane() {
        Label title = new Label(Messages.get("host.group.title"));
        title.getStyleClass().add("title-label");
        Button groupAddButton = new Button(Messages.get("host.group.add"));
        UiStyles.primary(groupAddButton);
        groupAddButton.setMaxWidth(Double.MAX_VALUE);
        groupAddButton.setOnAction(event -> popupAddHostGroupPan());

        groupListView = new ListView<>(leftItems);
        groupListView.setFixedCellSize(32);
        groupListView.getSelectionModel().setSelectionMode(SelectionMode.SINGLE);
        groupListView.setCellFactory(list -> new ListCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    return;
                }
                MultiEnvHostServerConfig config = configRegistry.getHostServerConfigMap().get(item);
                int count = config == null || config.getHostServerConfigList() == null
                        ? 0 : config.getHostServerConfigList().size();
                String current = multiEnvManager.getCurrentEnv() != null
                        && item.equals(multiEnvManager.getCurrentEnv().getEnv())
                        ? Messages.get("host.group.currentSuffix") : "";
                setText(item + " · " + count + current);
            }
        });
        groupListView.getSelectionModel().selectedItemProperty().addListener((obs, oldValue, newValue) -> {
            if (!refreshing) {
                renderHosts();
            }
        });
        groupListView.setPlaceholder(new Label(Messages.get("host.group.empty")));
        VBox.setVgrow(groupListView, Priority.ALWAYS);

        useEnvironmentButton = new Button(Messages.get("host.group.useForDeploy"));
        useEnvironmentButton.setDefaultButton(false);
        useEnvironmentButton.setOnAction(event -> useSelectedEnvironment());
        deleteEnvironmentButton = new Button(Messages.get("host.group.delete"));
        UiStyles.danger(deleteEnvironmentButton);
        deleteEnvironmentButton.setOnAction(event -> deleteSelectedGroup());
        HBox actions = new HBox(8, useEnvironmentButton, deleteEnvironmentButton);
        HBox.setHgrow(useEnvironmentButton, Priority.ALWAYS);
        useEnvironmentButton.setMaxWidth(Double.MAX_VALUE);

        VBox pane = new VBox(10, title, groupAddButton, groupListView, actions);
        pane.widthProperty().addListener((obs, oldWidth, newWidth) -> {
            boolean compact = newWidth.doubleValue() < 220;
            useEnvironmentButton.setText(Messages.get(compact ? "host.group.useForDeployShort" : "host.group.useForDeploy"));
            deleteEnvironmentButton.setText(Messages.get(compact ? "host.group.deleteShort" : "host.group.delete"));
        });
        pane.setPrefWidth(205);
        pane.setMinWidth(160);
        return pane;
    }

    private VBox createHostListPane() {
        searchField = new TextField();
        searchField.setPromptText(Messages.get("host.search.prompt"));
        searchField.textProperty().addListener((obs, oldValue, newValue) -> renderHosts());
        addHostButton = new Button(Messages.get("host.add"));
        UiStyles.primary(addHostButton);
        addHostButton.setOnAction(event -> popupHostPan(false));
        HBox toolbar = new HBox(8, searchField, addHostButton);
        HBox.setHgrow(searchField, Priority.ALWAYS);

        tableView = new TableView<>();
        UiStyles.denseTable(tableView);
        tableView.setItems(obsHostList);
        tableView.setRowFactory(EasyTableStyles.createHoverRowFactory());
        tableView.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        TableColumn<HostServerConfig, String> nameColumn = new TableColumn<>(Messages.get("host.column.name"));
        nameColumn.setCellValueFactory(cellData -> new SimpleStringProperty(displayName(cellData.getValue())));
        TableColumn<HostServerConfig, String> addressColumn = new TableColumn<>(Messages.get("main.serverAddress"));
        addressColumn.setCellValueFactory(cellData -> new SimpleStringProperty(address(cellData.getValue())));
        TableColumn<HostServerConfig, String> channelColumn = new TableColumn<>(Messages.get("host.column.channel"));
        channelColumn.setCellValueFactory(cellData -> new SimpleStringProperty(cellData.getValue().isAgentChannel() ? "Agent" : "SFTP"));
        TableColumn<HostServerConfig, String> statusColumn = new TableColumn<>(Messages.get("host.column.status"));
        statusColumn.setCellValueFactory(cellData -> new SimpleStringProperty(
                connectionStatuses.getOrDefault(stableHostId(cellData.getValue()), Messages.get("host.test.notTested"))));
        tableView.getColumns().setAll(nameColumn, addressColumn, channelColumn, statusColumn);
        tableView.getSelectionModel().selectedItemProperty().addListener((obs, oldValue, newValue) -> updateSelectionState());
        tableView.setOnMouseClicked(event -> {
            if (event.getClickCount() == 2 && tableView.getSelectionModel().getSelectedItem() != null) {
                popupHostPan(true);
            }
        });
        VBox.setVgrow(tableView, Priority.ALWAYS);
        VBox pane = new VBox(10, toolbar, tableView);
        pane.setMinWidth(300);
        return pane;
    }

    private ScrollPane createDetailsPane() {
        detailsPane = new VBox(10);
        detailsPane.setPadding(new Insets(4));
        ScrollPane scrollPane = new ScrollPane(detailsPane);
        scrollPane.setFitToWidth(true);
        scrollPane.setPrefWidth(320);
        scrollPane.setMinWidth(280);
        updateDetails(null);
        return scrollPane;
    }

    private HBox createBottomPane(SplitPane splitPane) {
        Button exportButton = new Button(Messages.get("common.export"));
        exportButton.setOnAction(event -> hostImportExport.exportHosts());
        Button importButton = new Button(Messages.get("common.import"));
        importButton.setOnAction(event -> hostImportExport.importHosts());
        statusLabel = new Label();
        statusLabel.setWrapText(true);
        HBox.setHgrow(statusLabel, Priority.ALWAYS);
        Button restoreLayoutButton = new Button(Messages.get("menu.file.restoreLayout"));
        restoreLayoutButton.setOnAction(event -> {
            settingsStage.setMaximized(false);
            settingsStage.setWidth(1120);
            settingsStage.setHeight(680);
            settingsStage.centerOnScreen();
            splitPane.setDividerPositions(0.18, 0.68);
        });
        Button closeButton = new Button(Messages.get("common.close"));
        closeButton.setCancelButton(true);
        closeButton.setOnAction(event -> settingsStage.close());
        HBox bottom = new HBox(10, importButton, exportButton, restoreLayoutButton, statusLabel, closeButton);
        bottom.setAlignment(Pos.CENTER_LEFT);
        bottom.setPadding(new Insets(0, 8, 8, 8));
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
        }
        if (!query.isEmpty() && filtered.isEmpty()) {
            tableView.setPlaceholder(new Label(Messages.get("host.search.empty", query)));
        } else {
            tableView.setPlaceholder(new Label(Messages.get("host.list.empty")));
        }
        groupListView.refresh();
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
        if (testHostButton != null) {
            testHostButton.setDisable(!hasSelection || stableHostId(selected).equals(testingHostId));
        }
        useEnvironmentButton.setDisable(!hasEnvironment || isCurrentEnvironment(groupListView.getSelectionModel().getSelectedItem()));
        deleteEnvironmentButton.setDisable(!hasEnvironment);
        updateDetails(selected);
    }

    private void updateDetails(HostServerConfig host) {
        detailsPane.getChildren().clear();
        Label title = new Label(host == null ? Messages.get("host.details.title") : displayName(host));
        title.getStyleClass().add("title-label");
        title.setWrapText(true);
        detailsPane.getChildren().add(title);
        if (host == null) {
            Label hint = new Label(Messages.get("host.details.empty"));
            hint.setWrapText(true);
            detailsPane.getChildren().add(hint);
            return;
        }
        GridPane grid = new GridPane();
        grid.setHgap(8);
        grid.setVgap(10);
        int row = 0;
        row = addDetail(grid, row, Messages.get("main.serverAddress"), address(host));
        row = addDetail(grid, row, Messages.get("host.column.username"), host.getUsername());
        row = addDetail(grid, row, Messages.get("host.column.channel"), host.isAgentChannel() ? "Agent" : "SFTP");
        row = addDetail(grid, row, Messages.get("host.form.authType"),
                host.isKeyAuth() ? Messages.get("host.form.authKey") : Messages.get("host.form.authPassword"));
        row = addDetail(grid, row, Messages.get("host.column.baseDir"), host.getBaseDir());
        row = addDetail(grid, row, Messages.get("host.column.backupDir"), host.getBackupDir());
        addDetail(grid, row, Messages.get("host.column.status"),
                connectionStatuses.getOrDefault(stableHostId(host), Messages.get("host.test.notTested")));
        detailsPane.getChildren().add(grid);

        editHostButton = new Button(Messages.get("common.edit"));
        editHostButton.setOnAction(event -> popupHostPan(true));
        testHostButton = new Button(Messages.get("host.testConnection"));
        testHostButton.setOnAction(event -> testSelectedHost());
        deleteHostButton = new Button(Messages.get("common.delete"));
        UiStyles.danger(deleteHostButton);
        deleteHostButton.setOnAction(event -> deleteHost());
        HBox actions = new HBox(8, editHostButton, testHostButton, deleteHostButton);
        detailsPane.getChildren().add(actions);
    }

    private int addDetail(GridPane grid, int row, String labelText, String value) {
        Label label = new Label(labelText);
        label.getStyleClass().add("secondary-label");
        Label valueLabel = new Label(value == null || value.isBlank() ? "—" : value);
        valueLabel.setWrapText(true);
        valueLabel.maxWidthProperty().bind(grid.widthProperty().subtract(135)
                .map(width -> Math.max(80, width.doubleValue())));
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
        UiStyles.primary(createButton);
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
        dialog.setScene(new Scene(content, 380, 180));
        UiStyles.apply(dialog.getScene());
        dialog.showAndWait();
    }

    public void popupHostPan(boolean isEdit) {
        HostServerConfig selectedHost = tableView.getSelectionModel().getSelectedItem();
        String title = groupListView.getSelectionModel().getSelectedItem();
        hostEditDialog.popupHostPan(isEdit, selectedHost, title, leftItems.isEmpty());
    }

    private void onHostSaved(int hostId) {
        pendingHostId = "id:" + hostId;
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
            connectionStatuses.remove(stableHostId(host));
            refreshHost();
            fireHostChangedListener();
            statusLabel.setText(Messages.get("host.delete.deleted", name));
        } catch (Exception e) {
            refreshHost();
            showAlert(settingsStage, Alert.AlertType.ERROR, Messages.get("common.error"),
                    Messages.get("host.delete.failed", name, e.getMessage()));
        }
    }

    private void testSelectedHost() {
        HostServerConfig host = tableView.getSelectionModel().getSelectedItem();
        if (host == null) {
            return;
        }
        String hostId = stableHostId(host);
        testingHostId = hostId;
        connectionStatuses.put(hostId, Messages.get("host.test.testing"));
        tableView.refresh();
        updateSelectionState();
        HostConnectionTester.test(host, error -> {
            testingHostId = null;
            String result = error == null ? Messages.get("host.test.successAt", java.time.LocalTime.now()
                    .withNano(0).format(java.time.format.DateTimeFormatter.ISO_LOCAL_TIME))
                    : Messages.get("host.test.failedInline", error);
            connectionStatuses.put(hostId, result);
            tableView.refresh();
            updateSelectionState();
            if (error != null) {
                statusLabel.setText(result);
            }
        });
    }

    private boolean confirm(String title, String message, String confirmText) {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        alert.initOwner(settingsStage);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(message);
        ButtonType cancel = new ButtonType(Messages.get("common.cancel"), ButtonBar.ButtonData.CANCEL_CLOSE);
        ButtonType confirm = new ButtonType(confirmText, ButtonBar.ButtonData.OK_DONE);
        alert.getButtonTypes().setAll(cancel, confirm);
        Optional<ButtonType> result = alert.showAndWait();
        return result.isPresent() && result.get() == confirm;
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
        Alert alert = new Alert(type);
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
