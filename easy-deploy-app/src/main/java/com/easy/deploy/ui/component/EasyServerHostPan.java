package com.easy.deploy.ui.component;

import com.easy.deploy.core.global.event.bean.EasyResult;
import com.easy.deploy.core.global.event.constant.EasyEventConstant;
import com.easy.deploy.core.global.event.manager.EasyNoticeEventManager;
import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.easy.deploy.core.reader.beans.config.MultiEnvHostServerConfig;
import com.easy.deploy.core.reader.manager.MultiEnvManager;
import com.easy.deploy.core.reader.registry.ConfigRegistry;
import com.easy.deploy.ui.component.common.EasyTableStyles;
import com.easy.deploy.util.SpringContextUtil;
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
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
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

    private TableView<HostServerConfig> tableView;
    private String displayedEnv;
    private boolean updatingSelection;
    private boolean updatingEnvironment;
    private Runnable manageHostsAction = () -> { };

    public EasyServerHostPan() {
        this(SpringContextUtil.getBean(ConfigRegistry.class), SpringContextUtil.getBean(MultiEnvManager.class));
    }

    EasyServerHostPan(ConfigRegistry configRegistry, MultiEnvManager multiEnvManager) {
        this.configRegistry = configRegistry;
        this.multiEnvManager = multiEnvManager;
        EasyNoticeEventManager.addListener(event -> {
            if (event.getSource() instanceof EasyResult result
                    && EasyEventConstant.EASY_RESULT_HOST_REFRESH.equals(result.getType()) && result.isSuccess()) {
                refresh();
            }
        });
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
        tableView.setRowFactory(EasyTableStyles.createHoverRowFactory());
        tableView.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);

        TableColumn<HostServerConfig, Boolean> selectColumn = new TableColumn<>(Messages.get("main.select"));
        selectColumn.setCellValueFactory(cellData -> selectionProperties.get(stableHostId(cellData.getValue())));
        selectColumn.setCellFactory(CheckBoxTableCell.forTableColumn(selectColumn));
        selectColumn.setEditable(true);
        selectColumn.setGraphic(selectAllCheckBox);
        selectColumn.setSortable(false);
        selectColumn.setPrefWidth(72);

        TableColumn<HostServerConfig, String> displayNameColumn = new TableColumn<>(Messages.get("host.column.name"));
        displayNameColumn.setCellValueFactory(new PropertyValueFactory<>("displayName"));
        displayNameColumn.setCellFactory(column -> new javafx.scene.control.TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                HostServerConfig host = empty ? null : getTableView().getItems().get(getIndex());
                setText(host == null ? null : displayName(host));
            }
        });

        TableColumn<HostServerConfig, String> addressColumn = new TableColumn<>(Messages.get("main.serverAddress"));
        addressColumn.setCellValueFactory(cellData -> new javafx.beans.property.SimpleStringProperty(hostAddress(cellData.getValue())));

        TableColumn<HostServerConfig, String> channelColumn = new TableColumn<>(Messages.get("host.column.channel"));
        channelColumn.setCellValueFactory(cellData -> new javafx.beans.property.SimpleStringProperty(
                cellData.getValue().isAgentChannel() ? "Agent" : "SFTP"));

        tableView.getColumns().setAll(selectColumn, displayNameColumn, addressColumn, channelColumn);
        selectionSummaryLabel.getStyleClass().add("server-selection-summary");
        refresh();
    }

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
            obsHostList.setAll(hosts);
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
    }

    private void updateEmptyPlaceholder() {
        if (displayedEnv == null) {
            tableView.setPlaceholder(new Label(Messages.get("main.noEnvironmentSelected")));
            return;
        }
        Label emptyLabel = new Label(Messages.get("main.noServersInEnvironment"));
        Button addButton = new Button(Messages.get("main.configureServers"));
        addButton.setOnAction(event -> manageHostsAction.run());
        VBox placeholder = new VBox(10, emptyLabel, addButton);
        placeholder.setAlignment(Pos.CENTER);
        tableView.setPlaceholder(placeholder);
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
        return host.getIp() + ':' + host.getPort();
    }

    static String displayName(HostServerConfig host) {
        return host.getDisplayName() == null || host.getDisplayName().isBlank()
                ? host.getUsername() + '@' + hostAddress(host) : host.getDisplayName();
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
