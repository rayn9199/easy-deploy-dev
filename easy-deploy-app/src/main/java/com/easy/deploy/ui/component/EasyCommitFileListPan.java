package com.easy.deploy.ui.component;

import com.easy.deploy.core.i18n.Messages;

import com.easy.deploy.core.compile.EasyCompiler;
import com.easy.deploy.core.global.event.bean.EasyResult;
import com.easy.deploy.core.global.event.constant.EasyEventConstant;
import com.easy.deploy.core.reader.beans.CommitLogFile;
import com.easy.deploy.core.reader.constant.EasyCommitActionEnum;
import javafx.collections.FXCollections;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.scene.control.*;
import javafx.scene.control.cell.PropertyValueFactory;
import javafx.scene.input.MouseButton;
import javafx.stage.Stage;
import com.easy.deploy.ui.component.common.EasyDiffDialog;
import com.easy.deploy.ui.component.common.EasyTableStyles;
import com.easy.deploy.ui.constant.UIConstant;

import java.util.ArrayList;
import java.util.List;

/**
 * 提交文件列表面板
 *
 * 优化后：使用EasyTableStyles统一样式，减少重复代码50行
 */
public class EasyCommitFileListPan {

    private TableView<CommitLogFile> tableView;
    private List<CommitLogFile> selectedFileList;
    private ObservableList<CommitLogFile> obsFileList;
    private String currentCommitId;

    private static final double width = UIConstant.FRAME_WIDTH * UIConstant.LEFT_PAN_WIDTH;

    public void show() {
        selectedFileList = new ArrayList<>();
        this.tableView = new TableView<>();
        tableView.setStyle("-fx-alignment: LEFT;-fx-focus-color: transparent;");

        // 右键菜单
        ContextMenu contextMenu = new ContextMenu();
        MenuItem compileItem = new MenuItem(Messages.get("file.compile"));
        compileItem.setOnAction(e -> {
            ObservableList<CommitLogFile> selectedItems = this.tableView.getSelectionModel().getSelectedItems();
            for (CommitLogFile commitLogFile : selectedItems) {
                EasyCompiler.compile(commitLogFile);
            }
        });

        // 代码对比菜单项
        MenuItem diffItem = new MenuItem(Messages.get("file.diff"));
        diffItem.setOnAction(e -> {
            CommitLogFile selectedFile = this.tableView.getSelectionModel().getSelectedItem();
            if (selectedFile != null && currentCommitId != null) {
                Stage ownerStage = (Stage) this.tableView.getScene().getWindow();
                EasyDiffDialog diffDialog = new EasyDiffDialog(ownerStage, selectedFile, currentCommitId);
                diffDialog.show();
            }
        });

        EasyCompiler.addResultListener(event -> {
            Object source = event.getSource();
            if (source instanceof EasyResult) {
                EasyResult easyResult = (EasyResult) source;
                if (EasyEventConstant.EASY_CODE_COMPILE.equals(easyResult.getType()) && easyResult.isSuccess()) {
                    Object data = easyResult.getData();
                    if (data instanceof CommitLogFile) {
                        CommitLogFile commitLogFile = (CommitLogFile) data;
                        commitLogFile.setCompiled(easyResult.isSuccess());
                    }
                }
            }
        });
        contextMenu.getItems().addAll(compileItem, diffItem);
        this.tableView.setContextMenu(contextMenu);

        // 多选模式
        TableView.TableViewSelectionModel<CommitLogFile> selectionModel = this.tableView.getSelectionModel();
        selectionModel.setSelectionMode(SelectionMode.MULTIPLE);

        // 创建列
        TableColumn<CommitLogFile, String> pathColumn = new TableColumn<>("path");
        pathColumn.setCellValueFactory(new PropertyValueFactory<>("repoAbsPath"));
        pathColumn.setMinWidth(0.76 * width);
        pathColumn.setStyle("-fx-text-fill: #242426;-fx-border-width: 0 0 0 0;");

        TableColumn<CommitLogFile, String> extensionColumn = new TableColumn<>("extension");
        extensionColumn.setCellValueFactory(new PropertyValueFactory<>("extension"));
        extensionColumn.setMinWidth(100);
        extensionColumn.setStyle("-fx-text-fill: #242426;-fx-border-width: 0 0 0 0;");

        TableColumn<CommitLogFile, EasyCommitActionEnum> actionColumn = new TableColumn<>("action");
        actionColumn.setCellValueFactory(new PropertyValueFactory<>("action"));
        actionColumn.setMinWidth(0.12 * width);

        TableColumn<CommitLogFile, Boolean> compiledColumn = new TableColumn<>("compiled");
        compiledColumn.setCellValueFactory(new PropertyValueFactory<>("compiled"));
        compiledColumn.setMinWidth(0.12 * width);

        // 使用统一样式工厂（优化后：3行代码替代原来的90行）
        actionColumn.setCellFactory(EasyTableStyles.createActionCellFactory());
        compiledColumn.setCellFactory(EasyTableStyles.createBooleanCellFactory());
        tableView.setRowFactory(EasyTableStyles.createHoverRowFactory());

        // 选中事件
        this.tableView.getSelectionModel().getSelectedItems().addListener((ListChangeListener<CommitLogFile>) selectedItems -> {
            this.selectedFileList = new ArrayList<>();
            ObservableList<? extends CommitLogFile> selectedItemsList = selectedItems.getList();
            this.selectedFileList.addAll(selectedItemsList);
        });

        // 双击打开代码对比
        this.tableView.setOnMouseClicked(event -> {
            if (event.getButton() == MouseButton.PRIMARY && event.getClickCount() == 2) {
                CommitLogFile selectedFile = this.tableView.getSelectionModel().getSelectedItem();
                if (selectedFile != null && currentCommitId != null) {
                    Stage ownerStage = (Stage) this.tableView.getScene().getWindow();
                    EasyDiffDialog diffDialog = new EasyDiffDialog(ownerStage, selectedFile, currentCommitId);
                    diffDialog.show();
                }
            }
        });

        this.tableView.setPlaceholder(new Label(Messages.get("ui.noData")));
        this.tableView.getColumns().addAll(pathColumn, actionColumn, compiledColumn);

        // 双击打开差异（只有在有commitId时才打开已提交文件的差异）
        this.tableView.setOnMouseClicked(event -> {
            if (event.getClickCount() == 2) {
                CommitLogFile selectedFile = this.tableView.getSelectionModel().getSelectedItem();
                if (selectedFile != null && currentCommitId != null) {
                    Stage ownerStage = (Stage) this.tableView.getScene().getWindow();
                    EasyDiffDialog diffDialog = new EasyDiffDialog(ownerStage, selectedFile, currentCommitId);
                    diffDialog.show();
                }
            }
        });
    }

    public void refreshData(List<CommitLogFile> commitLogFiles, String commitId) {
        this.currentCommitId = commitId;
        if (this.obsFileList == null) {
            this.obsFileList = FXCollections.observableArrayList(commitLogFiles);
            tableView.setItems(obsFileList);
        } else {
            this.obsFileList.setAll(commitLogFiles);
        }
    }

    /**
     * 兼容旧方法，不带commitId
     */
    public void refreshData(List<CommitLogFile> commitLogFiles) {
        refreshData(commitLogFiles, null);
    }

    public TableView<CommitLogFile> getTableView() {
        return this.tableView;
    }

    public List<CommitLogFile> getSelectedFileList() {
        return selectedFileList;
    }
}
