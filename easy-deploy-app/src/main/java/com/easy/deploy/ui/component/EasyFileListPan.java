package com.easy.deploy.ui.component;

import com.easy.deploy.core.compile.EasyCompiler;
import com.easy.deploy.core.global.event.bean.EasyResult;
import com.easy.deploy.core.global.event.constant.EasyEventConstant;
import com.easy.deploy.core.global.event.notice.EasyNoticeListener;
import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.core.reader.beans.CommitLogFile;
import com.easy.deploy.core.reader.constant.EasyCommitActionEnum;
import com.easy.deploy.ui.component.common.CheckedRow;
import com.easy.deploy.ui.component.common.EasyEmptyState;
import com.easy.deploy.ui.component.common.EasyIcons;
import com.easy.deploy.ui.component.common.EasyTableStyles;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.css.PseudoClass;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.control.cell.CheckBoxTableCell;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;

import java.util.List;

public abstract class EasyFileListPan {
    private static final PseudoClass CHECKED = PseudoClass.getPseudoClass("checked");
    private final TableView<CommitLogFile> table = new TableView<>();
    private final CheckBox selectAll = new CheckBox();
    private final Label count = new Label("0");
    private final FileSelection selection = new FileSelection(this::selectionChanged);
    private Runnable onSelectionChanged = () -> { };
    private List<CommitLogFile> selectedFiles = List.of();
    private final EasyNoticeListener compilerListener = event -> {
        if (event.getSource() instanceof EasyResult result && result.isSuccess()
                && EasyEventConstant.EASY_CODE_COMPILE.equals(result.getType())
                && result.getData() instanceof CommitLogFile file) {
            Platform.runLater(() -> file.setCompiled(true));
        }
    };

    protected abstract String displayPath(CommitLogFile file);
    protected abstract void compare(CommitLogFile file);
    protected boolean canCompare() { return true; }

    protected void setup(String emptyTitle, String emptyHint) {
        table.getStyleClass().add("file-table");
        table.setPlaceholder(EasyEmptyState.create(emptyTitle, emptyHint));
        table.setEditable(true);
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
        table.setRowFactory(view -> {
            var row = new CheckedRow<CommitLogFile>(selection::checked);
            row.setOnMouseClicked(event -> {
                if (!row.isEmpty() && canCompare() && event.getButton() == MouseButton.PRIMARY
                        && event.getClickCount() == 2) {
                    compare(row.getItem());
                }
            });
            return row;
        });

        table.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.SPACE && event.getTarget() == table) {
                List<CommitLogFile> rows = table.getSelectionModel().getSelectedItems();
                if (!rows.isEmpty()) {
                    selection.setChecked(rows, rows.stream().anyMatch(file -> !selection.checked(file).get()));
                }
                event.consume();
            }
        });

        selectAll.setAccessibleText(Messages.get("file.selectAll"));
        selectAll.setTooltip(new Tooltip(Messages.get("file.selectAll")));
        selectAll.setDisable(true);
        selectAll.setOnAction(event -> selection.setChecked(table.getItems(), selectAll.isSelected()));
        TableColumn<CommitLogFile, Boolean> check = new TableColumn<>();
        check.setGraphic(selectAll);
        check.setSortable(false);
        check.getStyleClass().add("check-column");
        check.setCellValueFactory(data -> selection.checked(data.getValue()));
        check.setCellFactory(CheckBoxTableCell.forTableColumn(check));
        fixedWidth(check, 46);

        TableColumn<CommitLogFile, String> path = new TableColumn<>(Messages.get("file.column.path"));
        path.setCellValueFactory(cell -> new ReadOnlyStringWrapper(displayPath(cell.getValue())));
        path.setCellFactory(column -> new FilePathCell());
        path.setMinWidth(160);
        TableColumn<CommitLogFile, EasyCommitActionEnum> action = new TableColumn<>(Messages.get("file.column.action"));
        action.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(cell.getValue().getAction()));
        action.setCellFactory(EasyTableStyles.createActionCellFactory());
        fixedWidth(action, 96);

        TableColumn<CommitLogFile, Boolean> built = new TableColumn<>(Messages.get("file.column.compiled"));
        built.setCellValueFactory(cell -> cell.getValue().compiledProperty());
        built.setCellFactory(column -> new TableCell<>() {
            @Override
            protected void updateItem(Boolean value, boolean empty) {
                super.updateItem(value, empty);
                CommitLogFile file = getTableRow() == null ? null : getTableRow().getItem();
                boolean java = file != null && "java".equalsIgnoreCase(file.getExtension());
                setText(empty ? null : java ? Messages.get(Boolean.TRUE.equals(value)
                        ? "file.compiled.yes" : "file.compiled.no") : "—");
            }
        });
        built.getStyleClass().add("muted-column");
        fixedWidth(built, 94);

        TableColumn<CommitLogFile, CommitLogFile> diff = new TableColumn<>(Messages.get("file.column.operation"));
        diff.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(cell.getValue()));
        diff.setSortable(false);
        fixedWidth(diff, 84);
        diff.setCellFactory(column -> new TableCell<>() {
            private final Button button = new Button(Messages.get("file.diffShort"), EasyIcons.diff());
            {
                button.getStyleClass().add("link-button");
                button.setOnAction(event -> compare(getItem()));
            }

            @Override
            protected void updateItem(CommitLogFile file, boolean empty) {
                super.updateItem(file, empty);
                setGraphic(empty || !canCompare() ? null : button);
                setText(!empty && !canCompare() ? "—" : null);
            }
        });
        table.getColumns().setAll(List.of(check, path, action, built, diff));

        MenuItem compile = new MenuItem(Messages.get("file.compile"));
        compile.setOnAction(event -> table.getSelectionModel().getSelectedItems().forEach(EasyCompiler::compile));
        MenuItem compare = new MenuItem(Messages.get("file.diff"));
        compare.setOnAction(event -> compare(table.getSelectionModel().getSelectedItem()));
        ContextMenu menu = new ContextMenu(compile, compare);
        menu.setOnShowing(event -> {
            compile.setDisable(table.getSelectionModel().isEmpty());
            compare.setDisable(!canCompare() || table.getSelectionModel().getSelectedItems().size() != 1);
        });
        table.setContextMenu(menu);
        EasyCompiler.addResultListener(compilerListener);
        count.getStyleClass().add("count-badge");
    }

    private static void fixedWidth(TableColumn<?, ?> column, double width) {
        column.setMinWidth(width);
        column.setMaxWidth(width);
        column.setReorderable(false);
    }

    protected void replaceFiles(List<CommitLogFile> files) {
        table.getSelectionModel().clearSelection();
        selection.replace(files);
        table.getItems().setAll(files);
        table.sort();
        table.refresh();
        if (!files.isEmpty()) table.scrollTo(0);
    }

    private void selectionChanged() {
        selectedFiles = selection.selected();
        int size = selectedFiles.size();
        int total = selection.size();
        selectAll.setDisable(total == 0);
        selectAll.setSelected(total > 0 && size == total);
        selectAll.setIndeterminate(size > 0 && size < total);
        count.setText(size == 0 ? String.valueOf(total) : size + " / " + total);
        count.pseudoClassStateChanged(CHECKED, size > 0);
        onSelectionChanged.run();
    }

    public void setOnSelectionChanged(Runnable action) { onSelectionChanged = action; }
    public void close() { EasyCompiler.removeResultListener(compilerListener); }
    public TableView<CommitLogFile> getTableView() { return table; }
    public Label getCountLabel() { return count; }
    public List<CommitLogFile> getSelectedFileList() { return selectedFiles; }

    private static final class FilePathCell extends TableCell<CommitLogFile, String> {
        private final Label name = new Label();
        private final Label folder = new Label();
        private final HBox path = new HBox(8, EasyIcons.file(), name, folder);
        FilePathCell() {
            path.setAlignment(Pos.CENTER_LEFT);
            folder.getStyleClass().add("file-folder");
            folder.setTextOverrun(OverrunStyle.CENTER_ELLIPSIS);
            folder.setMinWidth(0);
            folder.setPrefWidth(0);
            folder.setMaxWidth(Double.MAX_VALUE);
            name.setTextOverrun(OverrunStyle.CENTER_ELLIPSIS);
            name.maxWidthProperty().bind(widthProperty().multiply(0.76));
            HBox.setHgrow(folder, Priority.ALWAYS);
            path.prefWidthProperty().bind(widthProperty().subtract(22));
        }
        @Override
        protected void updateItem(String value, boolean empty) {
            super.updateItem(value, empty);
            if (empty || value == null) {
                setGraphic(null);
                setTooltip(null);
                return;
            }
            int split = value.lastIndexOf('/');
            name.setText(value.substring(split + 1));
            folder.setText(split > 0 ? value.substring(0, split) : "");
            setGraphic(path);
            CommitLogFile file = getTableRow().getItem();
            setTooltip(new Tooltip(file != null && file.getLocalAbsPath() != null ? file.getLocalAbsPath() : value));
        }
    }
}
