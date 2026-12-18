package com.easy.deploy.ui.component;

import com.easy.deploy.core.global.event.bean.EasyResult;
import com.easy.deploy.core.global.event.constant.EasyEventConstant;
import com.easy.deploy.core.global.event.manager.EasyNoticeEventManager;
import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.easy.deploy.core.reader.beans.config.MultiEnvHostServerConfig;
import com.easy.deploy.core.reader.manager.MultiEnvManager;
import com.easy.deploy.core.reader.registry.ConfigRegistry;
import com.easy.deploy.util.SpringContextUtil;
import com.easy.deploy.ui.component.common.CheckedRow;
import com.easy.deploy.ui.component.common.EasyTableStyles;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.cell.CheckBoxTableCell;
import javafx.scene.control.cell.PropertyValueFactory;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.control.TableRow;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.VBox;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class EasyServerHostPan {
    private final ConfigRegistry configRegistry;
    private final MultiEnvManager multiEnvManager;
    private final ObservableList<HostServerConfig> obsHostList = FXCollections.observableArrayList();
    private final Map<String, BooleanProperty> selectionProperties = new LinkedHashMap<>();
    private final Map<String, Set<String>> selectedHostIdsByEnv = new HashMap<>();
    private final ComboBox<String> environmentComboBox = new ComboBox<>();
    private final Label selectionSummaryLabel = new Label();
    private final Button manageHostsButton = new Button(Messages.get("main.configureServers"));
    private final CheckBox selectAllCheckBox = new CheckBox();
    private final com.easy.deploy.core.global.event.notice.EasyNoticeListener noticeListener;

    private TableView<HostServerConfig> tableView;
    private String displayedEnv;
    private boolean updatingSelection;
    private boolean updatingEnvironment;
    private Runnable onSelectionChanged = () -> { };
    private Runnable manageHostsAction = () -> { };

    public EasyServerHostPan() {
        this(SpringContextUtil.getBean(ConfigRegistry.class), SpringContextUtil.getBean(MultiEnvManager.class));
    }

    EasyServerHostPan(ConfigRegistry configRegistry, MultiEnvManager multiEnvManager) {
        this.configRegistry = configRegistry;
        this.multiEnvManager = multiEnvManager;
        noticeListener = event -> {
            if (event.getSource() instanceof EasyResult result
                    && EasyEventConstant.EASY_RESULT_HOST_REFRESH.equals(result.getType()) && result.isSuccess()) {
                refresh();
            }
        };
        EasyNoticeEventManager.addListener(noticeListener);
    }

    public void show() {
        environmentComboBox.setPromptText(Messages.get("main.noEnvironment"));
        environmentComboBox.setMaxWidth(Double.MAX_VALUE);
        environmentComboBox.setOnAction(event -> switchEnvironment());
        manageHostsButton.setOnAction(event -> manageHostsAction.run());
        selectAllCheckBox.setAccessibleText(Messages.get("main.selectAllServers"));
        selectAllCheckBox.setOnAction(event -> selectAll());

        tableView = new TableView<>();
        tableView.setItems(obsHostList);
        tableView.setEditable(true);
        tableView.setRowFactory(view -> {
            TableRow<HostServerConfig> row = new CheckedRow<>(host ->
                    selectionProperties.get(stableHostId(host)));
            row.setOnMouseClicked(event -> {
                if (!row.isEmpty() && event.getButton() == MouseButton.PRIMARY && event.getClickCount() == 1
                        && !isCheckboxClick(event.getPickResult().getIntersectedNode())) {
                    toggle(row.getItem());
                }
            });
            return row;
        });
        tableView.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.SPACE && event.getTarget() == tableView) {
                toggle(tableView.getFocusModel().getFocusedItem());
                event.consume();
            }
        });
        EasyTableStyles.fitScrollableColumns(tableView);

        TableColumn<HostServerConfig, Boolean> selectColumn = new TableColumn<>("");
        selectColumn.setCellValueFactory(cellData -> selectionProperties.get(stableHostId(cellData.getValue())));
        selectColumn.setCellFactory(column -> {
            CheckBoxTableCell<HostServerConfig, Boolean> cell = new CheckBoxTableCell<>();
            cell.getStyleClass().add("server-select-cell");
            return cell;
        });
        selectColumn.setEditable(true);
        selectColumn.setSortable(false);
        selectColumn.getStyleClass().add("check-column");
        selectColumn.setMinWidth(46);
        selectColumn.setMaxWidth(46);
        selectColumn.setReorderable(false);

        TableColumn<HostServerConfig, String> displayNameColumn = new TableColumn<>(Messages.get("main.serverNameAddress"));
        displayNameColumn.setMinWidth(160);
        displayNameColumn.setCellValueFactory(new PropertyValueFactory<>("displayName"));
        displayNameColumn.setPrefWidth(340);
        displayNameColumn.setCellFactory(column -> new javafx.scene.control.TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || getIndex() < 0 || getIndex() >= getTableView().getItems().size()) {
                    setText(null);
                    setGraphic(null);
                    return;
                }
                HostServerConfig host = getTableView().getItems().get(getIndex());
                Label name = new Label(displayName(host));
                name.getStyleClass().add("server-name");
                String endpoint = hostAddress(host);
                Label address = new Label(endpoint);
                setTooltip(new Tooltip(name.getText() + "\n" + endpoint));
                address.getStyleClass().add("server-address");
                VBox content = new VBox(2, name, address);
                content.setAlignment(Pos.CENTER_LEFT);
                setText(null);
                content.prefWidthProperty().bind(widthProperty().subtract(20));
                setGraphic(content);
            }
        });

        TableColumn<HostServerConfig, String> channelColumn = new TableColumn<>(Messages.get("host.column.channel"));
        channelColumn.setCellValueFactory(cellData -> new javafx.beans.property.SimpleStringProperty(
                cellData.getValue().isAgentChannel() ? "Agent" : "SFTP"));
        channelColumn.setPrefWidth(88);
        channelColumn.setMinWidth(88);
        channelColumn.setMaxWidth(88);
        channelColumn.setCellFactory(column -> new javafx.scene.control.TableCell<>() {
            @Override
            protected void updateItem(String channel, boolean empty) {
                super.updateItem(channel, empty);
                if (empty || channel == null) {
                    setText(null);
                    setGraphic(null);
                    return;
                }
                Label tag = new Label(channel);
                tag.getStyleClass().addAll("tag", "Agent".equals(channel) ? "info" : "neutral");
                setText(null);
                setGraphic(tag);
            }
        });

        tableView.getColumns().setAll(List.of(selectColumn, displayNameColumn, channelColumn));
        selectionSummaryLabel.getStyleClass().add("server-selection-summary");
        refresh();
    }

    private static boolean isCheckboxClick(javafx.scene.Node node) {
        while (node != null && !(node instanceof TableRow<?>)) {
            if (node instanceof CheckBox) return true;
            node = node.getParent();
        }
        return false;
    }

    private void toggle(HostServerConfig host) {
        if (host == null) return;
        BooleanProperty checked = selectionProperties.get(stableHostId(host));
        checked.set(!checked.get());
    }

    public void setOnSelectionChanged(Runnable action) { onSelectionChanged = action; }

    public void refresh() {
        configRegistry.refresh();
        multiEnvManager.refresh();
        refreshEnvironmentChoices();
        renderCurrentEnvironment();
    }

    private void refreshEnvironmentChoices() {
        updatingEnvironment = true;
        try {
            environmentComboBox.getItems().setAll(configRegistry.getHostServerConfigMap().keySet());
            MultiEnvHostServerConfig currentEnv = multiEnvManager.getCurrentEnv();
            environmentComboBox.getSelectionModel().select(currentEnv == null ? null : currentEnv.getEnv());
        } finally {
            updatingEnvironment = false;
        }
    }

    private void renderCurrentEnvironment() {
        MultiEnvHostServerConfig currentEnv = multiEnvManager.getCurrentEnv();
        displayedEnv = currentEnv == null ? null : currentEnv.getEnv();
        List<HostServerConfig> hosts = currentEnv == null || currentEnv.getHostServerConfigList() == null
                ? List.of() : currentEnv.getHostServerConfigList();
        Set<String> selectedIds = selectedHostIdsByEnv.computeIfAbsent(displayedEnv, key -> new HashSet<>());
        Set<String> availableIds = new HashSet<>();
        for (HostServerConfig host : hosts) {
            availableIds.add(stableHostId(host));
        }
        int removedSelections = selectedIds.size();
        selectedIds.retainAll(availableIds);
        removedSelections -= selectedIds.size();

        updatingSelection = true;
        try {
            selectionProperties.clear();
            for (HostServerConfig host : hosts) {
                String hostId = stableHostId(host);
                BooleanProperty selected = new SimpleBooleanProperty(selectedIds.contains(hostId));
                selected.addListener((observable, oldValue, newValue) -> {
                    if (updatingSelection) {
                        return;
                    }
                    if (newValue) {
                        selectedIds.add(hostId);
                    } else {
                        selectedIds.remove(hostId);
                    }
                    updateSelectionState();
                });
                selectionProperties.put(hostId, selected);
            }
            obsHostList.setAll(hosts);
            tableView.refresh();
        } finally {
            updatingSelection = false;
        }
        updateSelectionState(removedSelections);
        updateEmptyPlaceholder();
    }

    private void switchEnvironment() {
        if (updatingEnvironment) {
            return;
        }
        String selectedEnv = environmentComboBox.getSelectionModel().getSelectedItem();
        if (selectedEnv == null || selectedEnv.equals(displayedEnv)) {
            return;
        }
        try {
            multiEnvManager.switchTo(selectedEnv);
            renderCurrentEnvironment();
        } catch (Exception e) {
            refreshEnvironmentChoices();
            EasyHostSettingMenuAccess.showError(Messages.get("main.environmentSwitchFailed", selectedEnv, e.getMessage()));
        }
    }

    private void selectAll() {
        if (displayedEnv == null) {
            return;
        }
        Set<String> selectedIds = selectedHostIdsByEnv.computeIfAbsent(displayedEnv, key -> new HashSet<>());
        updatingSelection = true;
        try {
            boolean selected = selectAllCheckBox.isSelected();
            for (Map.Entry<String, BooleanProperty> entry : selectionProperties.entrySet()) {
                entry.getValue().set(selected);
                if (selected) {
                    selectedIds.add(entry.getKey());
                } else {
                    selectedIds.remove(entry.getKey());
                }
            }
        } finally {
            updatingSelection = false;
        }
        updateSelectionState();
    }

    private void updateSelectionState() {
        updateSelectionState(0);
    }

    private void updateSelectionState(int removedSelections) {
        int selectedCount = getSelectedHostCount();
        int total = obsHostList.size();
        updatingSelection = true;
        try {
            selectAllCheckBox.setDisable(total == 0);
            selectAllCheckBox.setSelected(total > 0 && selectedCount == total);
            selectAllCheckBox.setIndeterminate(selectedCount > 0 && selectedCount < total);
        } finally {
            updatingSelection = false;
        }
        String summary = Messages.get("main.selectedServers", selectedCount, total);
        if (removedSelections > 0) {
            summary += Messages.get("main.selectedServersRemoved", removedSelections);
        }
        selectionSummaryLabel.setText(summary);
        onSelectionChanged.run();
    }

    private void updateEmptyPlaceholder() {
        Label emptyLabel = new Label(Messages.get(displayedEnv == null
                ? "main.noEnvironmentSelected" : "main.noServersInEnvironment"));
        Button addButton = new Button(Messages.get("main.configureServers"));
        addButton.getStyleClass().add("link-button");
        addButton.setOnAction(event -> manageHostsAction.run());
        VBox placeholder = new VBox(4, emptyLabel, addButton);
        placeholder.setAlignment(Pos.CENTER);
        tableView.setPlaceholder(placeholder);
    }

    public void close() {
        EasyNoticeEventManager.removeListener(noticeListener);
    }

    public List<HostServerConfig> getAllSelectedHosts() {
        Set<String> selectedIds = selectedHostIdsByEnv.getOrDefault(displayedEnv, Set.of());
        List<HostServerConfig> result = new ArrayList<>();
        for (HostServerConfig host : obsHostList) {
            if (selectedIds.contains(stableHostId(host))) {
                result.add(host);
            }
        }
        return result;
    }

    public int getSelectedHostCount() {
        return selectedHostIdsByEnv.getOrDefault(displayedEnv, Set.of()).size();
    }

    public TableView<HostServerConfig> getTableView() {
        return tableView;
    }

    public ComboBox<String> getEnvironmentComboBox() {
        return environmentComboBox;
    }

    public Label getSelectionSummaryLabel() {
        return selectionSummaryLabel;
    }

    public Button getManageHostsButton() {
        return manageHostsButton;
    }

    public CheckBox getSelectAllCheckBox() {
        return selectAllCheckBox;
    }

    public void setManageHostsAction(Runnable manageHostsAction) {
        this.manageHostsAction = manageHostsAction == null ? () -> { } : manageHostsAction;
    }

    static String stableHostId(HostServerConfig host) {
        if (host.getId() > 0) {
            return "id:" + host.getId();
        }
        return "config:" + host.getEnv() + ':' + host.getIp() + ':' + host.getPort() + ':' + host.getUsername();
    }

    static String hostAddress(HostServerConfig host) {
        if (host.isAgentChannel()) return host.getAgentId();
        return host.getIp() + ':' + host.getPort();
    }

    static String displayName(HostServerConfig host) {
        if (host.getDisplayName() != null && !host.getDisplayName().isBlank()) return host.getDisplayName();
        return host.isAgentChannel() ? host.getAgentId() : host.getUsername() + '@' + hostAddress(host);
    }

    private static final class EasyHostSettingMenuAccess {
        private static void showError(String message) {
            javafx.scene.control.Alert alert = new javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.ERROR);
            alert.setTitle(Messages.get("common.error"));
            alert.setHeaderText(null);
            alert.setContentText(message);
            alert.showAndWait();
        }
    }
}
