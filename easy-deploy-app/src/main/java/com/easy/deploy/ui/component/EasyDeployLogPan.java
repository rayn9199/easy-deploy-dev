package com.easy.deploy.ui.component;

import com.easy.deploy.core.i18n.Messages;

import com.easy.deploy.core.deploy.executor.EasyFileDeployer;
import com.easy.deploy.core.deploy.executor.ZipFileUploader;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.MenuItem;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.Region;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.easy.deploy.core.deploy.bean.EasyLogMessage;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.stream.Collectors;

/**
 * 操作日志面板：结构化日志条目，虚拟化列表渲染，支持级别过滤、复制与自动滚动。
 */
public class EasyDeployLogPan {
    private static final Logger log = LoggerFactory.getLogger(EasyDeployLogPan.class);

    private static final EasyDeployLogPan easyDeployLogPan = new EasyDeployLogPan();

    /** 单条结构化日志 */
    public static class LogEntry {
        private final String time;
        private final String level;
        private final String message;

        LogEntry(String time, String level, String message) {
            this.time = time;
            this.level = level;
            this.message = message;
        }

        String render() {
            return time + "   " + level + "   " + message;
        }
    }

    private final LinkedBlockingQueue<EasyLogMessage> queue;

    private final ObservableList<LogEntry> allEntries;
    private final FilteredList<LogEntry> filteredEntries;
    private final ListView<LogEntry> logListView;
    private final ComboBox<String> levelFilter;
    private final CheckBox autoScrollCheck;
    private final Label countLabel;
    private final Label titleLabel;
    private final Button copyButton;
    private final MenuItem copyItem;
    private final VBox root;

    /** 列表最大保留条数，超出后裁掉最早的一批 */
    private static final int MAX_ENTRIES = 5000;
    private static final int TRIM_COUNT = 1000;

    private static final SimpleDateFormat sdf = new SimpleDateFormat("HH:mm:ss");

    public static EasyDeployLogPan getInstance() {
        return easyDeployLogPan;
    }

    private EasyDeployLogPan() {
        queue = new LinkedBlockingQueue<>();
        allEntries = FXCollections.observableArrayList();
        filteredEntries = new FilteredList<>(allEntries, entry -> true);

        logListView = new ListView<>(filteredEntries);
        logListView.getStyleClass().add("log-list");
        logListView.setCellFactory(list -> new LogCell());
        logListView.setPlaceholder(com.easy.deploy.ui.component.common.EasyEmptyState.create(
                Messages.get("log.emptyTitle"), Messages.get("log.emptyHint")));
        logListView.setFocusTraversable(true);

        levelFilter = new ComboBox<>();
        levelFilter.getItems().addAll(Messages.get("log.filter.all"),
                EasyLogMessage.LEVEL_INFO, EasyLogMessage.LEVEL_WARN, EasyLogMessage.LEVEL_ERROR);
        levelFilter.getSelectionModel().select(0);
        levelFilter.getStyleClass().add("filter-combo");
        levelFilter.setOnAction(event -> applyFilter());

        autoScrollCheck = new CheckBox(Messages.get("log.autoScroll"));
        autoScrollCheck.setSelected(true);

        // 复制按钮：复制选中条目，未选中时复制全部可见日志
        copyButton = new Button();
        copyButton.setGraphic(com.easy.deploy.ui.component.common.EasyIcons.copy());
        copyButton.getStyleClass().add("icon-button");
        copyButton.setAccessibleText(Messages.get("log.copy"));
        copyButton.setTooltip(new Tooltip(Messages.get("log.copy")));
        copyButton.setOnAction(event -> copySelection());
        ContextMenu contextMenu = new ContextMenu();
        copyItem = new MenuItem(Messages.get("log.copy"));
        copyItem.setOnAction(event -> copySelection());
        contextMenu.getItems().add(copyItem);
        logListView.setContextMenu(contextMenu);
        logListView.setOnKeyPressed(event -> {
            if (new KeyCodeCombination(KeyCode.C, KeyCombination.SHORTCUT_DOWN).match(event)
                    || event.getCode() == KeyCode.C && event.isControlDown()) {
                copySelection();
            }
        });

        titleLabel = new Label(Messages.get("log.title"));
        titleLabel.getStyleClass().add("section-header");
        javafx.scene.shape.SVGPath filterIcon = com.easy.deploy.ui.component.common.EasyIcons.filter();
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox header = new HBox(8, titleLabel, spacer, filterIcon, levelFilter, copyButton);
        header.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        header.getStyleClass().add("card-header");
        countLabel = new Label(Messages.get("log.count", 0));
        countLabel.getStyleClass().add("section-count");
        Region footerSpacer = new Region();
        HBox.setHgrow(footerSpacer, Priority.ALWAYS);
        HBox footer = new HBox(8, autoScrollCheck, footerSpacer, countLabel);
        footer.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        footer.getStyleClass().add("log-footer");
        root = new VBox(header, logListView, footer);
        VBox.setVgrow(logListView, Priority.ALWAYS);
        root.getStyleClass().add("log-panel");

        EasyFileDeployer.addMessageListener(message -> {
            Object messageObj = message.getSource();
            if (messageObj instanceof EasyLogMessage) {
                queue.offer((EasyLogMessage) messageObj);
            }
        });
        ZipFileUploader.addMessageListener(message -> {
            Object messageObj = message.getSource();
            if (messageObj instanceof EasyLogMessage) {
                queue.offer((EasyLogMessage) messageObj);
            }
        });
        Thread printer = new Thread(this::printLogTask, "easy-log-printer");
        printer.setDaemon(true);
        printer.start();
    }

    private void applyFilter() {
        String selected = levelFilter.getSelectionModel().getSelectedItem();
        filteredEntries.setPredicate(entry -> {
            String all = Messages.get("log.filter.all");
            return all.equals(selected) || entry.level.equals(selected);
        });
        updateCountLabel();
    }

    private void updateCountLabel() {
        if (countLabel != null) {
            countLabel.setText(Messages.get("log.count", filteredEntries.size()));
        }
    }

    private void printLogTask() {
        while (true) {
            try {
                EasyLogMessage message = queue.take();
                Platform.runLater(() -> {
                    String timeStr = message.isLogTimestamp() ? sdf.format(new Date()) : "";
                    append(new LogEntry(timeStr, message.getLevel(), message.getMessage()));
                });
            } catch (Exception e) {
                log.error(Messages.log("ui.log.logTaskFailed"), e);
            }
        }
    }

    private void append(LogEntry entry) {
        allEntries.add(entry);
        if (allEntries.size() > MAX_ENTRIES) {
            allEntries.remove(0, TRIM_COUNT);
        }
        updateCountLabel();
        if (autoScrollCheck.isSelected()) {
            logListView.scrollTo(Math.max(0, filteredEntries.size() - 1));
        }
    }

    private void copySelection() {
        java.util.List<LogEntry> selected = logListView.getSelectionModel().getSelectedItems();
        String text = (selected.isEmpty() ? filteredEntries : selected).stream()
                .map(LogEntry::render)
                .collect(Collectors.joining("\n"));
        if (text.isEmpty()) {
            return;
        }
        ClipboardContent content = new ClipboardContent();
        content.putString(text);
        Clipboard.getSystemClipboard().setContent(content);
    }

    public void log(String message) {
        queue.offer(new EasyLogMessage(message));
    }

    public void logNoTimestamp(String message) {
        queue.offer(new EasyLogMessage(message, false));
    }

    public void refreshLocale() {
        titleLabel.setText(Messages.get("log.title"));
        autoScrollCheck.setText(Messages.get("log.autoScroll"));
        int selectedIndex = levelFilter.getSelectionModel().getSelectedIndex();
        levelFilter.getItems().setAll(Messages.get("log.filter.all"),
                EasyLogMessage.LEVEL_INFO, EasyLogMessage.LEVEL_WARN, EasyLogMessage.LEVEL_ERROR);
        levelFilter.getSelectionModel().select(Math.max(0, selectedIndex));
        copyButton.setAccessibleText(Messages.get("log.copy"));
        copyButton.getTooltip().setText(Messages.get("log.copy"));
        copyItem.setText(Messages.get("log.copy"));
        logListView.setPlaceholder(com.easy.deploy.ui.component.common.EasyEmptyState.create(
                Messages.get("log.emptyTitle"), Messages.get("log.emptyHint")));
        updateCountLabel();
    }

    /**
     * 结构化日志视图（过滤器 + 虚拟化列表）
     */
    public VBox getLogView() {
        return root;
    }

    private static class LogCell extends ListCell<LogEntry> {
        LogCell() {
            getStyleClass().add("mono");
        }

        @Override
        protected void updateItem(LogEntry entry, boolean empty) {
            super.updateItem(entry, empty);
            getStyleClass().removeAll("cell-log-error", "cell-log-warn");
            if (empty || entry == null) {
                setText(null);
                setGraphic(null);
                return;
            }
            Label time = new Label(entry.time);
            time.getStyleClass().add("log-time");
            time.setMinWidth(54);
            Label level = new Label(entry.level);
            level.getStyleClass().add("log-level");
            level.setMinWidth(32);
            Label message = new Label(entry.message);
            message.getStyleClass().add("log-message");
            HBox content = new HBox(10, time, level, message);
            content.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
            setText(null);
            setGraphic(content);
            if (EasyLogMessage.LEVEL_ERROR.equals(entry.level)) {
                getStyleClass().add("cell-log-error");
            } else if (EasyLogMessage.LEVEL_WARN.equals(entry.level)) {
                getStyleClass().add("cell-log-warn");
            }
        }
    }
}
