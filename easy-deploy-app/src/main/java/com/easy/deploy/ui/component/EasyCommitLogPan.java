package com.easy.deploy.ui.component;

import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.core.reader.beans.CommitLogEntity;
import com.easy.deploy.core.reader.factory.EasyRepoReaderFactory;
import com.easy.deploy.ui.component.common.EasyEmptyState;
import com.easy.deploy.ui.component.common.EasyTableStyles;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.scene.control.*;

import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class EasyCommitLogPan {
    private final TableView<CommitLogEntity> table = new TableView<>();
    private List<CommitLogEntity> allCommits = List.of();
    private String query = "";

    public void show() {
        table.getStyleClass().add("commit-table");
        table.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        TableColumn<CommitLogEntity, String> revision = new TableColumn<>(Messages.get("commit.column.revision"));
        revision.setCellValueFactory(cell -> new ReadOnlyStringWrapper(cell.getValue().getCommitId()));
        revision.setCellFactory(EasyTableStyles.createRevisionCellFactory());
        revision.setMinWidth(94);
        revision.setMaxWidth(104);
        revision.getStyleClass().add("revision");

        TableColumn<CommitLogEntity, String> author = new TableColumn<>(Messages.get("commit.column.author"));
        author.setCellValueFactory(cell -> new ReadOnlyStringWrapper(cell.getValue().getAuthor()));
        author.setCellFactory(EasyTableStyles.createEllipsisCellFactory(false));
        author.setMinWidth(98);
        author.setMaxWidth(136);
        author.setPrefWidth(114);
        author.getStyleClass().add("muted-column");

        TableColumn<CommitLogEntity, Date> date = new TableColumn<>(Messages.get("commit.column.date"));
        date.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(cell.getValue().getDate()));
        date.setMinWidth(110);
        date.setMaxWidth(124);
        date.setCellFactory(EasyTableStyles.createDateCellFactory("MM-dd HH:mm"));
        date.getStyleClass().add("muted-column");

        TableColumn<CommitLogEntity, String> message = new TableColumn<>(Messages.get("commit.column.message"));
        message.setCellValueFactory(cell -> new ReadOnlyStringWrapper(cell.getValue().getComment()));
        message.setCellFactory(EasyTableStyles.createEllipsisCellFactory(false));
        message.setMinWidth(145);

        TableColumn<CommitLogEntity, Integer> files = new TableColumn<>(Messages.get("commit.column.files"));
        files.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(cell.getValue().getLogFileList().size()));
        files.setMinWidth(68);
        files.setMaxWidth(74);
        files.getStyleClass().add("number-column");
        table.getColumns().setAll(List.of(revision, message, author, date, files));
        search("");
    }

    public List<CommitLogEntity> readCommits() {
        return EasyRepoReaderFactory.getCommitLogReader().read();
    }

    public void displayCommits(List<CommitLogEntity> commits) {
        allCommits = commits;
        search(query);
    }

    public void search(String phrase) {
        query = phrase.strip().toLowerCase(Locale.ROOT);
        var terms = Arrays.stream(query.split("\\|"))
                .map(group -> Arrays.stream(group.split("&")).map(String::strip).filter(s -> !s.isEmpty()).toList())
                .filter(group -> !group.isEmpty()).toList();
        var matches = terms.isEmpty() ? allCommits : allCommits.stream()
                .filter(commit -> terms.stream().anyMatch(group -> group.stream().allMatch(term -> matches(commit, term))))
                .toList();
        boolean noMatch = !allCommits.isEmpty() && matches.isEmpty();
        table.setPlaceholder(EasyEmptyState.create(
                Messages.get(noMatch ? "commits.noMatch" : "commits.emptyTitle"),
                Messages.get(noMatch ? "commits.tryAgain" : "commits.emptyHint")));
        table.getSelectionModel().clearSelection();
        table.getItems().setAll(matches);
        table.sort();
        if (!matches.isEmpty()) {
            table.getSelectionModel().selectFirst();
            table.scrollTo(0);
        }
    }

    static boolean matches(CommitLogEntity commit, String term) {
        return contains(commit.getCommitId(), term) || contains(commit.getAuthor(), term)
                || contains(commit.getComment(), term) || commit.getLogFileList().stream()
                .anyMatch(file -> contains(file.getLocalAbsPath(), term) || contains(file.getRepoAbsPath(), term));
    }

    private static boolean contains(String text, String term) {
        return text != null && text.toLowerCase(Locale.ROOT).contains(term);
    }

    public TableView<CommitLogEntity> getTableView() { return table; }
    public int getRowCount() { return table.getItems().size(); }
}
