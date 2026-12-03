package com.easy.deploy.ui.component;

import com.easy.deploy.core.i18n.Messages;

import com.easy.deploy.core.reader.beans.CommitLogEntity;
import com.easy.deploy.core.reader.beans.CommitLogFile;
import com.easy.deploy.core.reader.constant.EasyCommitActionEnum;
import com.easy.deploy.core.reader.factory.EasyRepoReaderFactory;
import com.easy.deploy.core.reader.interfaces.ICommitLogReader;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.scene.control.*;
import javafx.scene.control.cell.PropertyValueFactory;
import javafx.scene.text.Text;
import com.easy.deploy.ui.component.common.EasyTableStyles;
import com.easy.deploy.ui.constant.UIConstant;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 提交日志面板
 *
 * 优化后：使用EasyTableStyles统一样式，减少重复代码50行
 */
public class EasyCommitLogPan {

    private TableView<CommitLogEntity> tableView;
    private ObservableList<CommitLogEntity> obsCommitLogList;
    private List<CommitLogEntity> allCommitLog;
    private String searchPhrase;

    private static final double width = UIConstant.FRAME_WIDTH * UIConstant.LEFT_PAN_WIDTH;

    public void show() {
        this.obsCommitLogList = FXCollections.observableArrayList(new ArrayList<>());
        this.tableView = new TableView<>(this.obsCommitLogList);
        this.tableView.setPlaceholder(new Label(Messages.get("ui.noData")));
        this.tableView.setStyle("-fx-focus-color: transparent; ");

        // 多选模式
        TableView.TableViewSelectionModel<CommitLogEntity> selectionModel = this.tableView.getSelectionModel();
        selectionModel.setSelectionMode(SelectionMode.MULTIPLE);

        // 创建列
        TableColumn<CommitLogEntity, String> commitIdColumn = new TableColumn<>("Revision");
        commitIdColumn.setCellValueFactory(new PropertyValueFactory<>("commitId"));
        commitIdColumn.setMinWidth(0.07 * width);
        commitIdColumn.setStyle("-fx-text-fill: #242426;-fx-border-width: 0 0 0 0;");

        TableColumn<CommitLogEntity, Set<EasyCommitActionEnum>> actionsColumn = new TableColumn<>("Actions");
        actionsColumn.setCellValueFactory(new PropertyValueFactory<>("actions"));
        actionsColumn.setMinWidth(0.11 * width);
        actionsColumn.setStyle("-fx-text-fill: #242426;-fx-border-width: 0 0 0 0;");

        TableColumn<CommitLogEntity, String> authorColumn = new TableColumn<>("Author");
        authorColumn.setCellValueFactory(new PropertyValueFactory<>("author"));
        authorColumn.setMinWidth(0.11 * width);
        authorColumn.setStyle("-fx-text-fill: #242426;-fx-border-width: 0 0 0 0;");

        TableColumn<CommitLogEntity, Date> dateColumn = new TableColumn<>("Date");
        dateColumn.setCellValueFactory(new PropertyValueFactory<>("date"));
        dateColumn.setMinWidth(0.18 * width);
        dateColumn.setStyle("-fx-text-fill: #242426;-fx-border-width: 0 0 0 0;");

        TableColumn<CommitLogEntity, Integer> commentColumn = new TableColumn<>("Message");
        commentColumn.setCellValueFactory(new PropertyValueFactory<>("comment"));
        commentColumn.setMinWidth(width * 0.53);
        commentColumn.setStyle("-fx-text-fill: #242426;-fx-border-width: 0 0 0 0;");

        // 使用统一样式工厂（优化后：3行代码替代原来的70行）
        actionsColumn.setCellFactory(EasyTableStyles.createActionSetCellFactory());
        dateColumn.setCellFactory(EasyTableStyles.createDateCellFactory());
        tableView.setRowFactory(EasyTableStyles.createHoverRowFactory());

        tableView.getColumns().addAll(commitIdColumn, actionsColumn, authorColumn, dateColumn, commentColumn);
    }

    public void refresh() {
        ICommitLogReader commitLogReader = EasyRepoReaderFactory.getCommitLogReader();
        this.allCommitLog = commitLogReader.read();
        this.obsCommitLogList.setAll(allCommitLog);

        if (this.searchPhrase != null && this.searchPhrase.length() > 0) {
            search(this.searchPhrase);
        }
    }

    private void autoFitTableColumns() {
        for (TableColumn<?, ?> column : tableView.getColumns()) {
            Text text = new Text(column.getText());
            double maxWidth = text.getLayoutBounds().getWidth();

            for (int i = 0; i < tableView.getItems().size(); i++) {
                Object cellData = column.getCellData(i);
                if (cellData != null) {
                    text = new Text(cellData.toString());
                    double cellWidth = text.getLayoutBounds().getWidth();
                    maxWidth = Math.max(maxWidth, cellWidth);
                }
            }
            column.setPrefWidth(maxWidth + 20);
        }
    }

    /**
     * 搜索
     */
    public void search(String searchPhrase) {
        if (searchPhrase == null) {
            return;
        }
        this.searchPhrase = searchPhrase;
        String[] orKeywords = this.searchPhrase.split("\\|");

        List<CommitLogEntity> filteredCommitLogEntities = this.allCommitLog.stream().filter(entity -> {
            for (String orKeyword : orKeywords) {
                String[] andKeywords = orKeyword.split("&");
                boolean andMatched = true;
                for (String andKeyword : andKeywords) {
                    boolean matched = false;
                    if (entity.getCommitId() != null && entity.getCommitId().contains(andKeyword)) {
                        matched = true;
                    }
                    if (entity.getAuthor() != null && entity.getAuthor().contains(andKeyword)) {
                        matched = true;
                    }
                    if (entity.getComment() != null && entity.getComment().contains(andKeyword)) {
                        matched = true;
                    }
                    for (CommitLogFile logFile : entity.getLogFileList()) {
                        if (logFile.getLocalAbsPath() != null && logFile.getLocalAbsPath().contains(andKeyword)) {
                            matched = true;
                        }
                    }
                    andMatched = matched;
                    if (!andMatched) {
                        break;
                    }
                }
                if (andMatched) {
                    return true;
                }
            }
            return false;
        }).collect(Collectors.toList());

        tableView.getSelectionModel().clearSelection();
        this.obsCommitLogList.setAll(filteredCommitLogEntities);
        tableView.getSelectionModel().select(0);
    }

    public TableView<CommitLogEntity> getTableView() {
        return tableView;
    }
}
