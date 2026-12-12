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
        this.tableView.setPlaceholder(com.easy.deploy.ui.component.common.EasyEmptyState.create(
                Messages.get("commits.emptyTitle"), Messages.get("commits.emptyHint")));

        // 多选模式
        TableView.TableViewSelectionModel<CommitLogEntity> selectionModel = this.tableView.getSelectionModel();
        selectionModel.setSelectionMode(SelectionMode.MULTIPLE);

        tableView.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);

        TableColumn<CommitLogEntity, String> commitIdColumn = new TableColumn<>(Messages.get("commit.column.revision"));
        commitIdColumn.setCellValueFactory(new PropertyValueFactory<>("commitId"));
        commitIdColumn.setPrefWidth(width * 0.13);

        TableColumn<CommitLogEntity, String> authorColumn = new TableColumn<>(Messages.get("commit.column.author"));
        authorColumn.setCellValueFactory(new PropertyValueFactory<>("author"));
        authorColumn.setPrefWidth(width * 0.11);

        TableColumn<CommitLogEntity, Date> dateColumn = new TableColumn<>(Messages.get("commit.column.date"));
        dateColumn.setCellValueFactory(new PropertyValueFactory<>("date"));
        dateColumn.setPrefWidth(width * 0.18);

        TableColumn<CommitLogEntity, String> commentColumn = new TableColumn<>(Messages.get("commit.column.message"));
        commentColumn.setCellValueFactory(new PropertyValueFactory<>("comment"));
        commentColumn.setPrefWidth(width * 0.52);

        TableColumn<CommitLogEntity, String> filesColumn = new TableColumn<>(Messages.get("commit.column.files"));
        filesColumn.setCellValueFactory(entity -> new javafx.beans.property.SimpleStringProperty(
                entity.getValue().getLogFileList() == null ? "0" : String.valueOf(entity.getValue().getLogFileList().size())));
        filesColumn.setMinWidth(64);
        filesColumn.setPrefWidth(72);
        filesColumn.setStyle("-fx-alignment: CENTER-RIGHT;");

        commitIdColumn.setCellFactory(EasyTableStyles.createRevisionCellFactory());
        dateColumn.setCellFactory(EasyTableStyles.createDateCellFactory("MM-dd HH:mm"));
        commentColumn.setCellFactory(EasyTableStyles.createEllipsisCellFactory(false));
        tableView.setRowFactory(EasyTableStyles.createHoverRowFactory());

        tableView.getColumns().addAll(commitIdColumn, authorColumn, dateColumn, commentColumn, filesColumn);
    }

    public void refresh() {
        ICommitLogReader commitLogReader = EasyRepoReaderFactory.getCommitLogReader();
        List<CommitLogEntity> commits = commitLogReader.read();
        javafx.application.Platform.runLater(() -> {
            this.allCommitLog = commits;
            this.obsCommitLogList.setAll(allCommitLog);
            if (this.searchPhrase != null && !this.searchPhrase.isEmpty()) {
                search(this.searchPhrase);
            }
        });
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

    /** 当前显示（含搜索过滤）的提交记录条数 */
    public int getRowCount() {
        return obsCommitLogList == null ? 0 : obsCommitLogList.size();
    }
}
