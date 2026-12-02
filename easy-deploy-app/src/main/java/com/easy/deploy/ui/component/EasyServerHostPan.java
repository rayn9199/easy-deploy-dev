package com.easy.deploy.ui.component;

import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.easy.deploy.core.reader.beans.config.MultiEnvHostServerConfig;
import com.easy.deploy.core.reader.manager.MultiEnvManager;
import com.easy.deploy.core.reader.registry.ConfigRegistry;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.scene.control.CheckBox;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.cell.CheckBoxTableCell;
import javafx.scene.control.cell.PropertyValueFactory;
import com.easy.deploy.core.global.event.constant.EasyEventConstant;
import com.easy.deploy.core.global.event.bean.EasyResult;
import com.easy.deploy.core.global.event.manager.EasyNoticeEventManager;

import java.util.*;

/**
 * 服务器列表
 */
public class EasyServerHostPan {
    private TableView<HostServerConfig> tableView;

    private CheckBox selectAllCheckBox;

    // 用 Map 存储复选框状态
    private final Map<HostServerConfig, BooleanProperty> selectionMap = new HashMap<>();

    private ObservableList<HostServerConfig> obsHostList = FXCollections.observableArrayList();

    public EasyServerHostPan() {
        EasyNoticeEventManager.addListener(event -> {
            Object source = event.getSource();
            if (source instanceof EasyResult) {
                EasyResult result = (EasyResult) source;
                if (EasyEventConstant.EASY_RESULT_HOST_REFRESH.equals(result.getType()) && result.isSuccess()) {
                    refresh();
                }
            }
        });
    }

    public void show() {
        // 创建 TableView
        this.tableView = new TableView<>();
        this.tableView.setItems(this.obsHostList);
        tableView.setEditable(true);
        this.tableView.setStyle("-fx-focus-color: transparent;");

        TableColumn<HostServerConfig, String> displayNameColumn = new TableColumn<>("name");
        displayNameColumn.setCellValueFactory(new PropertyValueFactory<>("displayName"));
        displayNameColumn.setMinWidth(100);
        displayNameColumn.setStyle("-fx-text-fill: #242426;-fx-border-width: 0 0 0 0;");

        TableColumn<HostServerConfig, String> ipColumn = new TableColumn<>("ip");
        ipColumn.setCellValueFactory(new PropertyValueFactory<>("ip"));
        ipColumn.setMinWidth(100);
        ipColumn.setStyle("-fx-text-fill: #242426;-fx-border-width: 0 0 0 0;");

        TableColumn<HostServerConfig, String> usernameColumn = new TableColumn<>("username");
        usernameColumn.setCellValueFactory(new PropertyValueFactory<>("username"));
        usernameColumn.setMinWidth(100);
        usernameColumn.setStyle("-fx-text-fill: #242426;-fx-border-width: 0 0 0 0;");

        // 创建 Select 列（带复选框）
        TableColumn<HostServerConfig, Boolean> selectColumn = new TableColumn<>("");
        selectColumn.setCellValueFactory(cellData -> {
            HostServerConfig host = cellData.getValue();
            return selectionMap.get(host);
        }); // 绑定布尔属性
        selectColumn.setCellFactory(CheckBoxTableCell.forTableColumn(selectColumn)); // 使用 CheckBoxTableCell
        selectColumn.setEditable(true);
        selectColumn.setStyle("-fx-text-fill: #242426;-fx-border-width: 0 0 0 0;");

        this.selectAllCheckBox = new CheckBox("");
        selectColumn.setGraphic(this.selectAllCheckBox);
        this.selectAllCheckBox.selectedProperty().addListener((observable, oldValue, newValue) -> {
            Set<HostServerConfig> keys = this.selectionMap.keySet();
            for (HostServerConfig host : keys) {
                this.selectionMap.get(host).set(newValue);
            }
        });

        tableView.setRowFactory(tv -> new TableRow<HostServerConfig>() {
            @Override
            protected void updateItem(HostServerConfig config, boolean empty) {
                super.updateItem(config, empty);
                // 如果该行不为空，并且满足某种条件
                if (config != null && !empty) {
                    // delete把文字设置成红色
//                    if (logFile.getAction() == EasyCommitActionEnum.DELETE) {
////                        setStyle("-fx-background-color: #fc9797;");
//                    } else {
//                        setStyle(""); // 清除样式
//                    }
                    // 悬停效果：鼠标移到行上时动态修改样式
                    setOnMouseEntered(event -> {
                        // 鼠标移出后恢复原样
                        setStyle("-fx-background-color: rgb(204,231,254);-fx-border-width: 0 0 0 0;");
                    });

                    setOnMouseExited(event -> {
                        if (!isSelected()) {
                            setStyle("-fx-border-width: 0 0 0 0;");
                        }
                    });

                    selectedProperty().addListener((obs, wasSelected, isNowSelected) -> {
                        if (isNowSelected) {
                            setStyle("-fx-background-color: rgb(204,231,254);");
                        } else {
                            setStyle("");
                        }
                    });


                } else {
                    // 清除样式
                    setStyle("");
                }
            }
        });

        // 将列添加到 TableView 中
        tableView.getColumns().addAll(selectColumn, ipColumn, displayNameColumn, usernameColumn);
    }

    // 创建一组表格的数据 (ObservableList)
    public void refresh() {
        MultiEnvHostServerConfig currentEnv = com.easy.deploy.util.SpringContextUtil.getBean(MultiEnvManager.class).getCurrentEnv();
        if (currentEnv == null) {
            return;
        }
        this.selectionMap.clear();
        List<HostServerConfig> hostServerConfigList = currentEnv.getHostServerConfigList();
        // 设置表格的数据源
        this.obsHostList.setAll(hostServerConfigList);
        for (HostServerConfig host : this.obsHostList) {
            BooleanProperty simpleBooleanProperty = new SimpleBooleanProperty(false);
            this.selectionMap.put(host, simpleBooleanProperty); // 初始化复选框为 false
            simpleBooleanProperty.addListener((observable, oldValue, newValue) -> {
                boolean allSelected = this.selectionMap.values().stream().allMatch(BooleanProperty::getValue);
                boolean noneSelected = this.selectionMap.values().stream().noneMatch(BooleanProperty::getValue);
                if (allSelected) {
                    this.selectAllCheckBox.setSelected(true);
                    selectAllCheckBox.setIndeterminate(false);
                } else if (noneSelected){
                    this.selectAllCheckBox.setSelected(false);
                    selectAllCheckBox.setIndeterminate(false);
                } else {
                    selectAllCheckBox.setIndeterminate(true); // 部分选中状态
                }
            });

        }
//        tableView.getSelectionModel().select(0);
    }

    public TableView<HostServerConfig> getTableView() {
        return tableView;
    }

    /**
     * 获取选中的服务器列表
     */
    public List<HostServerConfig> getAllSelectedHosts() {
        List<HostServerConfig> selectedHosts = new ArrayList<>();
        for (Map.Entry<HostServerConfig, BooleanProperty> entry : selectionMap.entrySet()) {
            if (entry.getValue().get()) { // 如果复选框的值为 true
                selectedHosts.add(entry.getKey()); // 添加对应的 HostServerConfig
            }
        }
        return selectedHosts;
    }
}
