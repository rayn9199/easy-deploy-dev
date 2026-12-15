package com.easy.deploy.ui.component;

import com.easy.deploy.core.i18n.Messages;

import com.easy.deploy.core.compile.EasyCompiler;
import com.easy.deploy.core.deploy.transform.DeployFileTransformer;
import com.easy.deploy.core.reader.beans.CommitLogFile;
import com.easy.deploy.core.reader.util.PathUtils;
import com.easy.deploy.core.reader.constant.EasyCommitActionEnum;
import com.easy.deploy.core.reader.factory.EasyRepoReaderFactory;
import com.easy.deploy.core.reader.interfaces.ILocalRepoFileReader;
import javafx.collections.FXCollections;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.scene.control.*;
import javafx.scene.control.cell.PropertyValueFactory;
import com.easy.deploy.core.global.event.constant.EasyEventConstant;
import javafx.scene.input.MouseButton;
import javafx.stage.Stage;
import com.easy.deploy.ui.component.common.EasyDiffDialog;
import com.easy.deploy.ui.component.common.EasyTableStyles;
import com.easy.deploy.ui.constant.UIConstant;
import com.easy.deploy.core.global.event.bean.EasyResult;

import java.util.ArrayList;
import java.util.List;

/**
 * 本地文件列表面板
 *
 * 优化后：使用EasyTableStyles统一样式，减少重复代码50行
 */
public class EasyLocalFileListPan {

    private TableView<CommitLogFile> tableView;
    private List<CommitLogFile> selectedFileList;
    private ObservableList<CommitLogFile> obsFileList;
    private com.easy.deploy.core.global.event.notice.EasyNoticeListener compilerResultListener;
    private final java.util.Map<CommitLogFile, javafx.beans.property.BooleanProperty> checkedStates =
            new java.util.IdentityHashMap<>();
    private final Label countLabel = new Label();
    private final Label selectedCountLabel = new Label(Messages.get("localFiles.selected", 0, 0));

    private static final double width = UIConstant.FRAME_WIDTH * UIConstant.LEFT_PAN_WIDTH;

    public void show() {
        selectedFileList = new ArrayList<>();
        this.tableView = new TableView<>();
        this.tableView.setEditable(true);
        this.tableView.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        this.tableView.setPlaceholder(com.easy.deploy.ui.component.common.EasyEmptyState.create(
                Messages.get("localFiles.emptyTitle"), Messages.get("localFiles.emptyHint")));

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
            if (selectedFile != null) {
                Stage ownerStage = (Stage) this.tableView.getScene().getWindow();
                EasyDiffDialog diffDialog = new EasyDiffDialog(ownerStage, selectedFile);
                diffDialog.show();
            }
        });

        compilerResultListener = event -> {
            Object source = event.getSource();
            if (source instanceof EasyResult easyResult
                    && EasyEventConstant.EASY_CODE_COMPILE.equals(easyResult.getType()) && easyResult.isSuccess()
                    && easyResult.getData() instanceof CommitLogFile commitLogFile) {
                commitLogFile.setCompiled(true);
            }
        };
        EasyCompiler.addResultListener(compilerResultListener);
        contextMenu.getItems().addAll(compileItem, diffItem);
        this.tableView.setContextMenu(contextMenu);

        tableView.setStyle("-fx-alignment: LEFT;");

        // 多选模式
        TableView.TableViewSelectionModel<CommitLogFile> selectionModel = this.tableView.getSelectionModel();
        selectionModel.setSelectionMode(SelectionMode.MULTIPLE);

        TableColumn<CommitLogFile, Boolean> selectColumn = new TableColumn<>("");
        selectColumn.setCellValueFactory(cell -> checkedState(cell.getValue()));
        selectColumn.setCellFactory(column -> {
            javafx.scene.control.cell.CheckBoxTableCell<CommitLogFile, Boolean> cell =
                    new javafx.scene.control.cell.CheckBoxTableCell<>();
            cell.getStyleClass().add("file-select-cell");
            return cell;
        });
        selectColumn.setPrefWidth(44);
        selectColumn.setMinWidth(44);
        selectColumn.setMaxWidth(44);
        selectColumn.setSortable(false);

        TableColumn<CommitLogFile, String> pathColumn = new TableColumn<>(Messages.get("file.column.path"));
        pathColumn.setCellValueFactory(cell -> new javafx.beans.property.SimpleStringProperty(
                displayPath(cell.getValue())));
        pathColumn.setPrefWidth(0.62 * width);

        TableColumn<CommitLogFile, String> extensionColumn = new TableColumn<>(Messages.get("file.column.extension"));
        extensionColumn.setCellValueFactory(new PropertyValueFactory<>("extension"));
        extensionColumn.setMinWidth(100);

        TableColumn<CommitLogFile, EasyCommitActionEnum> actionColumn = new TableColumn<>(Messages.get("file.column.action"));
        actionColumn.setCellValueFactory(new PropertyValueFactory<>("action"));
        actionColumn.setPrefWidth(0.14 * width);

        TableColumn<CommitLogFile, Boolean> compiledColumn = new TableColumn<>(Messages.get("file.column.compiled"));
        compiledColumn.setCellValueFactory(column -> column.getValue().compiledProperty());
        compiledColumn.setPrefWidth(0.14 * width);

        TableColumn<CommitLogFile, String> diffColumn = new TableColumn<>(Messages.get("file.column.operation"));
        diffColumn.setPrefWidth(0.10 * width);
        diffColumn.setCellFactory(column -> new TableCell<>() {
            private final Button diffButton = new Button(Messages.get("file.diffShort"));

            {
                diffButton.getStyleClass().add("link-button");
                diffButton.setOnAction(event -> {
                    CommitLogFile file = getTableRow() == null ? null : getTableRow().getItem();
                    if (file != null) {
                        Stage ownerStage = (Stage) tableView.getScene().getWindow();
                        new EasyDiffDialog(ownerStage, file).show();
                    }
                });
            }

            @Override
            protected void updateItem(String value, boolean empty) {
                super.updateItem(value, empty);
                setText(null);
                setGraphic(empty ? null : diffButton);
            }
        });

        // 使用统一样式工厂（优化后：3行代码替代原来的90行）
        pathColumn.setCellFactory(column -> new TableCell<>() {
            {
                setTextOverrun(javafx.scene.control.OverrunStyle.CENTER_ELLIPSIS);
            }

            @Override
            protected void updateItem(String value, boolean empty) {
                super.updateItem(value, empty);
                setText(empty ? null : value);
                CommitLogFile file = empty || getTableRow() == null ? null : getTableRow().getItem();
                setTooltip(file == null || file.getLocalAbsPath() == null
                        ? null : new Tooltip(file.getLocalAbsPath()));
            }
        });
        actionColumn.setCellFactory(EasyTableStyles.createActionCellFactory());
        compiledColumn.setCellFactory(EasyTableStyles.createBooleanCellFactory());
        tableView.setRowFactory(EasyTableStyles.createHoverRowFactory());

        // 选中事件
        this.tableView.getSelectionModel().getSelectedItems().addListener(
                (ListChangeListener<CommitLogFile>) selectedItems -> updateSelectedFiles());

        // 双击打开代码对比
        this.tableView.setOnMouseClicked(event -> {
            if (event.getButton() == MouseButton.PRIMARY && event.getClickCount() == 2) {
                CommitLogFile selectedFile = this.tableView.getSelectionModel().getSelectedItem();
                if (selectedFile != null) {
                    Stage ownerStage = (Stage) this.tableView.getScene().getWindow();
                    EasyDiffDialog diffDialog = new EasyDiffDialog(ownerStage, selectedFile);
                    diffDialog.show();
                }
            }
        });

        this.tableView.getColumns().addAll(selectColumn, pathColumn, actionColumn, compiledColumn, diffColumn);
        countLabel.getStyleClass().add("section-count");
        selectedCountLabel.getStyleClass().add("section-count");

        // 双击打开差异（允许通过双击直接查看diff）
        this.tableView.setOnMouseClicked(event -> {
            if (event.getClickCount() == 2) {
                CommitLogFile selectedFile = this.tableView.getSelectionModel().getSelectedItem();
                if (selectedFile != null) {
                    Stage ownerStage = (Stage) this.tableView.getScene().getWindow();
                    EasyDiffDialog diffDialog = new EasyDiffDialog(ownerStage, selectedFile);
                    diffDialog.show();
                }
            }
        });
    }

    private static String displayPath(CommitLogFile file) {
        String localPath = file.getLocalAbsPath() == null ? "" : file.getLocalAbsPath().replace('\\', '/');
        String repoPath = file.getRepoAbsPath() == null ? "" : file.getRepoAbsPath().replace('\\', '/');
        String path = localPath.isBlank() ? repoPath : localPath;
        try {
            com.easy.deploy.core.reader.manager.MultiRepoManager manager =
                    com.easy.deploy.util.SpringContextUtil.getBean(
                            com.easy.deploy.core.reader.manager.MultiRepoManager.class);
            com.easy.deploy.core.reader.beans.config.MultiRepositoryConfig repo = manager.getCurrentRepo();
            if (repo != null && repo.getRepositoryConfig() != null) {
                String root = repo.getRepositoryConfig().getLocalRepoRoot();
                if (root != null) {
                    return PathUtils.toProjectRelativePath(path, root).replace('\\', '/');
                }
            }
        } catch (Exception ignored) {
        }
        return path;
    }

    private javafx.beans.property.BooleanProperty checkedState(CommitLogFile file) {
        return checkedStates.computeIfAbsent(file, key -> {
            javafx.beans.property.BooleanProperty property = new javafx.beans.property.SimpleBooleanProperty(false);
            property.addListener((observable, oldValue, newValue) -> updateSelectedFiles());
            return property;
        });
    }

    private void updateSelectedFiles() {
        List<CommitLogFile> selected = new ArrayList<>();
        if (obsFileList != null) {
            for (CommitLogFile file : obsFileList) {
                if (checkedStates.containsKey(file) && checkedStates.get(file).get()) {
                    selected.add(file);
                }
            }
        }
        for (CommitLogFile file : tableView.getSelectionModel().getSelectedItems()) {
            if (!selected.contains(file)) {
                selected.add(file);
            }
        }
        selectedFileList = selected;
        updateSelectedLabel();
    }

    public void refresh() {
        ILocalRepoFileReader localRepoFileReader = EasyRepoReaderFactory.getLocalRepoFileReader();
        List<CommitLogFile> localFileList = localRepoFileReader.read();
        // 按修改时间倒序排列
        localFileList.sort((f1, f2) -> Long.compare(f2.getLastModifyTime(), f1.getLastModifyTime()));
        DeployFileTransformer.fillDeployInfo(localFileList);

        javafx.application.Platform.runLater(() -> {
            checkedStates.clear();
            if (this.obsFileList == null) {
                this.obsFileList = FXCollections.observableArrayList(localFileList);
                tableView.setItems(obsFileList);
            } else {
                this.obsFileList.setAll(localFileList);
            }
            updateSelectedFiles();
        });
    }

    private void updateSelectedLabel() {
        int total = obsFileList == null ? 0 : obsFileList.size();
        int selected = selectedFileList == null ? 0 : selectedFileList.size();
        countLabel.setText(String.valueOf(total));
        selectedCountLabel.setText(Messages.get("localFiles.selected", selected, total));
    }

    public void close() {
        if (compilerResultListener != null) {
            EasyCompiler.removeResultListener(compilerResultListener);
            compilerResultListener = null;
        }
    }

    public Label getCountLabel() {
        return countLabel;
    }

    public Label getSelectedCountLabel() {
        return selectedCountLabel;
    }

    public TableView<CommitLogFile> getTableView() {
        return this.tableView;
    }

    public List<CommitLogFile> getSelectedFileList() {
        return selectedFileList;
    }
}
