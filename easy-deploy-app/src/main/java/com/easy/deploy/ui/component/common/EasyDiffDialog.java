package com.easy.deploy.ui.component.common;

import com.easy.deploy.ui.theme.EasyTheme;

import com.easy.deploy.core.i18n.Messages;

import com.easy.deploy.core.reader.beans.CommitLogFile;
import com.easy.deploy.core.reader.beans.DiffContent;
import com.easy.deploy.core.reader.factory.EasyRepoReaderFactory;
import com.easy.deploy.core.reader.interfaces.IDiffReader;
import com.easy.deploy.core.reader.util.PathUtils;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.SplitPane;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;
import com.easy.deploy.ui.constant.UIConstant;

import java.util.*;

/**
 * 代码对比对话框
 *
 * 类似TortoiseGit/TortoiseSVN的左右分栏对比显示
 * 左边显示旧版本，右边显示新版本
 * 支持跳转到上一个/下一个改动位置
 */
public class EasyDiffDialog {

    private final Stage ownerStage;
    private final CommitLogFile commitLogFile;
    private final String commitId;
    private final boolean isUncommitted;

    // 样式常量 - 与发布工具主界面保持一致
    private static final String BG_COLOR = "#ffffff";
    private static final String HEADER_BG = "rgba(208,232,252,0.4)";
    private static final String BORDER_COLOR = "#e0e0e0";
    private static final String TITLE_COLOR = "#3a3abd";
    private static final String LINE_NUM_BG = "#f5f5f5";
    private static final String LINE_NUM_COLOR = "#999999";
    private static final String TEXT_COLOR = "#333333";

    // 差异行样式 - 与EasyTableStyles颜色一致
    private static final String DELETED_BG = "#ffe0e0";      // 浅红色背景
    private static final String DELETED_TEXT = "#c73333";    // 红色文字（删除）
    private static final String ADDED_BG = "#e0ffe0";        // 浅绿色背景
    private static final String ADDED_TEXT = "#2d8f2d";      // 绿色文字（新增）
    private static final String EMPTY_BG = "#f0f0f0";        // 灰色背景（占位）
    private static final String UNCHANGED_BG = "#ffffff";    // 白色背景

    // 按钮样式 - 简洁优雅风格
    private static final String BTN_STYLE = "-fx-background-color: transparent; -fx-border-color: #cccccc; " +
            "-fx-border-width: 1; -fx-border-radius: 3; -fx-background-radius: 3; " +
            "-fx-cursor: hand; -fx-padding: 4 12; -fx-font-size: 12px;";
    private static final String BTN_HOVER_STYLE = "-fx-background-color: #e8f4fc; -fx-border-color: #4a9eda; " +
            "-fx-border-width: 1; -fx-border-radius: 3; -fx-background-radius: 3; " +
            "-fx-cursor: hand; -fx-padding: 4 12; -fx-font-size: 12px; -fx-text-fill: #1a73e8;";

    private ScrollPane leftScrollPane;
    private ScrollPane rightScrollPane;
    private VBox leftContentBox;
    private VBox rightContentBox;
    private boolean isSyncing = false;
    private List<Integer> changePositions = new ArrayList<>();  // 改动行的位置
    private int currentChangeIndex = -1;
    private Label positionLabel;

    /**
     * 构造未提交文件的对比对话框
     */
    public EasyDiffDialog(Stage ownerStage, CommitLogFile commitLogFile) {
        this.ownerStage = ownerStage;
        this.commitLogFile = commitLogFile;
        this.commitId = null;
        this.isUncommitted = true;
    }

    /**
     * 构造已提交文件的对比对话框
     */
    public EasyDiffDialog(Stage ownerStage, CommitLogFile commitLogFile, String commitId) {
        this.ownerStage = ownerStage;
        this.commitLogFile = commitLogFile;
        this.commitId = commitId;
        this.isUncommitted = false;
    }

    /**
     * 显示对话框
     */
    public void show() {
        Stage dialogStage = new Stage();
        String fileName = PathUtils.getFileName(commitLogFile.getLocalAbsPath());
        dialogStage.setTitle(Messages.get("diff.title", fileName));
        dialogStage.initModality(Modality.WINDOW_MODAL);
        dialogStage.initOwner(ownerStage);

        // 获取差异内容
        IDiffReader diffReader = EasyRepoReaderFactory.getDiffReader();
        DiffContent diffContent;
        if (isUncommitted) {
            diffContent = diffReader.getUncommittedDiffContent(commitLogFile);
        } else {
            diffContent = diffReader.getCommittedDiffContent(commitLogFile, commitId);
        }

        // 计算差异并对齐行
        DiffResult diffResult = computeDiff(diffContent.getOldContent(), diffContent.getNewContent());

        // 创建左侧面板（旧版本）
        VBox leftPane = createDiffPane(
                diffContent.getOldTitle(),
                diffResult.oldLines,
                diffResult.oldLineTypes,
                diffResult.oldLineNums,
                true
        );

        // 创建右侧面板（新版本）
        VBox rightPane = createDiffPane(
                diffContent.getNewTitle(),
                diffResult.newLines,
                diffResult.newLineTypes,
                diffResult.newLineNums,
                false
        );

        // 同步滚动
        synchronizeScroll();

        // 创建分割面板
        SplitPane splitPane = new SplitPane();
        splitPane.setOrientation(Orientation.HORIZONTAL);
        splitPane.getItems().addAll(leftPane, rightPane);
        splitPane.setDividerPositions(0.5);
        splitPane.setStyle("-fx-background-color: " + BG_COLOR + ";");

        VBox root = new VBox();
        root.setStyle("-fx-background-color: " + BG_COLOR + ";");

        // 顶部工具栏
        HBox toolBar = createToolBar();

        // 文件路径标签
        Label pathLabel = new Label(Messages.get("diff.file", commitLogFile.getLocalAbsPath()));
        pathLabel.setStyle("-fx-text-fill: #666666; -fx-font-size: 12px; -fx-padding: 5 10;");
        pathLabel.setMaxWidth(Double.MAX_VALUE);

        HBox headerBox = new HBox(10);
        headerBox.setAlignment(Pos.CENTER_LEFT);
        headerBox.setStyle("-fx-background-color: " + HEADER_BG + "; -fx-border-color: " + BORDER_COLOR + "; -fx-border-width: 0 0 1 0;");
        headerBox.setPadding(new Insets(5, 10, 5, 10));
        HBox.setHgrow(pathLabel, Priority.ALWAYS);
        headerBox.getChildren().addAll(pathLabel, toolBar);

        VBox.setVgrow(splitPane, Priority.ALWAYS);
        root.getChildren().addAll(headerBox, splitPane);

        com.easy.deploy.ui.component.common.WindowChrome.installWithHeader(
                dialogStage, root, UIConstant.FRAME_WIDTH * 0.85, UIConstant.FRAME_HEIGHT * 0.9);
        dialogStage.show();

        // 窗口显示后，延迟跳转到第一个改动（确保布局完成）
        javafx.application.Platform.runLater(() -> {
            if (!changePositions.isEmpty()) {
                jumpToChange(0);
            } else {
                positionLabel.setText(Messages.get("diff.noChanges"));
            }
        });
    }

    /**
     * 创建工具栏
     */
    private HBox createToolBar() {
        HBox toolBar = new HBox(8);
        toolBar.setAlignment(Pos.CENTER_RIGHT);

        // 上一个改动按钮
        Button prevBtn = new Button(Messages.get("diff.previous"));
        prevBtn.setStyle(BTN_STYLE);
        prevBtn.setOnMouseEntered(e -> prevBtn.setStyle(BTN_HOVER_STYLE));
        prevBtn.setOnMouseExited(e -> prevBtn.setStyle(BTN_STYLE));
        prevBtn.setOnAction(e -> jumpToPrevChange());

        // 下一个改动按钮
        Button nextBtn = new Button(Messages.get("diff.next"));
        nextBtn.setStyle(BTN_STYLE);
        nextBtn.setOnMouseEntered(e -> nextBtn.setStyle(BTN_HOVER_STYLE));
        nextBtn.setOnMouseExited(e -> nextBtn.setStyle(BTN_STYLE));
        nextBtn.setOnAction(e -> jumpToNextChange());

        // 位置标签
        positionLabel = new Label("0/0");
        positionLabel.setStyle("-fx-text-fill: #666666; -fx-font-size: 12px; -fx-min-width: 50; -fx-alignment: center;");

        toolBar.getChildren().addAll(prevBtn, positionLabel, nextBtn);
        return toolBar;
    }

    /**
     * 跳转到上一个改动
     */
    private void jumpToPrevChange() {
        if (changePositions.isEmpty()) return;
        currentChangeIndex--;
        if (currentChangeIndex < 0) {
            currentChangeIndex = changePositions.size() - 1;
        }
        jumpToChange(currentChangeIndex);
    }

    /**
     * 跳转到下一个改动
     */
    private void jumpToNextChange() {
        if (changePositions.isEmpty()) return;
        currentChangeIndex++;
        if (currentChangeIndex >= changePositions.size()) {
            currentChangeIndex = 0;
        }
        jumpToChange(currentChangeIndex);
    }

    /**
     * 跳转到指定改动位置
     */
    private void jumpToChange(int index) {
        if (index < 0 || index >= changePositions.size()) return;
        currentChangeIndex = index;

        int lineIndex = changePositions.get(index);

        // 使用 Platform.runLater 确保布局完成后再滚动
        javafx.application.Platform.runLater(() -> {
            if (lineIndex < leftContentBox.getChildren().size()) {
                javafx.scene.Node targetNode = leftContentBox.getChildren().get(lineIndex);

                // 计算目标节点在内容区域中的位置
                double contentHeight = leftContentBox.getBoundsInLocal().getHeight();
                double viewportHeight = leftScrollPane.getViewportBounds().getHeight();
                double nodeY = targetNode.getBoundsInParent().getMinY();

                if (contentHeight > viewportHeight) {
                    // 计算滚动位置，让目标行显示在视口中间偏上的位置
                    double scrollableHeight = contentHeight - viewportHeight;
                    double targetY = Math.max(0, nodeY - viewportHeight * 0.3);
                    double vvalue = Math.min(1.0, targetY / scrollableHeight);
                    leftScrollPane.setVvalue(vvalue);
                }
            }
        });

        // 更新位置标签
        positionLabel.setText((currentChangeIndex + 1) + "/" + changePositions.size());
    }

    /**
     * 创建差异显示面板
     */
    private VBox createDiffPane(String title, List<String> lines, List<LineType> lineTypes,
                                 List<Integer> lineNums, boolean isLeftSide) {
        VBox pane = new VBox();
        pane.setStyle("-fx-background-color: " + BG_COLOR + ";");

        // 标题标签
        Label titleLabel = new Label(title);
        titleLabel.setStyle("-fx-text-fill: " + TITLE_COLOR + "; -fx-font-size: 13px; -fx-font-weight: bold; " +
                "-fx-padding: 8 10; -fx-background-color: " + HEADER_BG + "; " +
                "-fx-border-color: " + BORDER_COLOR + "; -fx-border-width: 0 0 1 0;");
        titleLabel.setMaxWidth(Double.MAX_VALUE);

        // 创建内容区域
        VBox contentBox = new VBox();
        contentBox.setStyle("-fx-background-color: " + BG_COLOR + ";");

        // 用于记录是否在改动块中
        boolean inChangeBlock = false;

        // 收集所有内容用于复制全部
        StringBuilder allContent = new StringBuilder();

        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            LineType type = lineTypes.get(i);
            Integer lineNum = lineNums.get(i);

            HBox lineBox = createLineBox(lineNum, line, type);
            contentBox.getChildren().add(lineBox);

            // 收集内容
            allContent.append(line).append("\n");

            // 记录改动位置（只在左侧记录）
            if (isLeftSide) {
                boolean isChangeLine = (type == LineType.DELETED || type == LineType.EMPTY);

                if (isChangeLine) {
                    // 如果不在改动块中，说明是新改动块的开始
                    if (!inChangeBlock) {
                        changePositions.add(i);
                        inChangeBlock = true;
                    }
                } else {
                    // 遇到未改动行，结束当前改动块
                    inChangeBlock = false;
                }
            }
        }

        // 给内容区域添加右键菜单（复制全部）
        String allContentStr = allContent.toString();
        ContextMenu paneContextMenu = new ContextMenu();
        MenuItem copyAllItem = new MenuItem(Messages.get("diff.copyAll"));
        copyAllItem.setOnAction(e -> {
            Clipboard clipboard = Clipboard.getSystemClipboard();
            ClipboardContent clipboardContent = new ClipboardContent();
            clipboardContent.putString(allContentStr);
            clipboard.setContent(clipboardContent);
        });
        paneContextMenu.getItems().add(copyAllItem);
        contentBox.setOnContextMenuRequested(e -> {
            paneContextMenu.show(contentBox, e.getScreenX(), e.getScreenY());
        });

        // 放入ScrollPane
        ScrollPane scrollPane = new ScrollPane(contentBox);
        scrollPane.setFitToWidth(true);
        scrollPane.setStyle("-fx-background: " + BG_COLOR + "; -fx-background-color: " + BG_COLOR + "; " +
                "-fx-border-width: 0;");
        scrollPane.setHbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scrollPane.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);

        if (isLeftSide) {
            leftScrollPane = scrollPane;
            leftContentBox = contentBox;
        } else {
            rightScrollPane = scrollPane;
            rightContentBox = contentBox;
        }

        VBox.setVgrow(scrollPane, Priority.ALWAYS);
        pane.getChildren().addAll(titleLabel, scrollPane);

        return pane;
    }

    /**
     * 创建单行显示组件
     */
    private HBox createLineBox(Integer lineNum, String content, LineType type) {
        HBox lineBox = new HBox();
        lineBox.setMinHeight(15);
        lineBox.setMaxHeight(22);
        lineBox.setAlignment(Pos.CENTER_LEFT);

        // 确定背景色、文字颜色和前缀符号
        String bgColor;
        String textColor;
        String prefix;

        switch (type) {
            case DELETED:
                bgColor = DELETED_BG;
                textColor = DELETED_TEXT;
                prefix = "- ";
                break;
            case ADDED:
                bgColor = ADDED_BG;
                textColor = ADDED_TEXT;
                prefix = "+ ";
                break;
            case EMPTY:
                bgColor = EMPTY_BG;
                textColor = LINE_NUM_COLOR;
                prefix = "  ";
                break;
            default:
                bgColor = UNCHANGED_BG;
                textColor = TEXT_COLOR;
                prefix = "  ";
        }

        lineBox.setStyle("-fx-background-color: " + bgColor + ";");

        // 行号标签
        Label lineNumLabel = new Label(lineNum != null ? String.format("%4d", lineNum) : "    ");
        lineNumLabel.setStyle("-fx-text-fill: " + LINE_NUM_COLOR + "; " +
                "-fx-font-family: 'Consolas', 'Menlo', 'Monaco', 'Courier New', monospace; -fx-font-size: 12px; " +
                "-fx-padding: 2 8; -fx-background-color: " + LINE_NUM_BG + "; " +
                "-fx-border-color: #e0e0e0; -fx-border-width: 0 1 0 0;");
        lineNumLabel.setMinWidth(50);
        lineNumLabel.setAlignment(Pos.CENTER_RIGHT);

        // 前缀标签（+/-/空格）
        Label prefixLabel = new Label(prefix);
        prefixLabel.setStyle("-fx-text-fill: " + textColor + "; " +
                "-fx-font-family: 'Consolas', 'Menlo', 'Monaco', 'Courier New', monospace; -fx-font-size: 12px; " +
                "-fx-font-weight: bold; -fx-padding: 2 2 2 5;");
        prefixLabel.setMinWidth(20);

        // 内容标签（支持右键复制）
        Label contentLabel = new Label(content);
        contentLabel.setStyle("-fx-text-fill: " + textColor + "; " +
                "-fx-font-family: 'Consolas', 'Menlo', 'Monaco', 'Courier New', monospace; -fx-font-size: 12px; " +
                "-fx-padding: 2 5;");
        contentLabel.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(contentLabel, Priority.ALWAYS);

        // 添加右键复制菜单
        ContextMenu contextMenu = new ContextMenu();
        MenuItem copyItem = new MenuItem(Messages.get("diff.copyLine"));
        copyItem.setOnAction(e -> {
            Clipboard clipboard = Clipboard.getSystemClipboard();
            ClipboardContent clipboardContent = new ClipboardContent();
            clipboardContent.putString(content);
            clipboard.setContent(clipboardContent);
        });
        contextMenu.getItems().add(copyItem);
        contentLabel.setContextMenu(contextMenu);
        lineNumLabel.setContextMenu(contextMenu);
        prefixLabel.setContextMenu(contextMenu);

        lineBox.getChildren().addAll(lineNumLabel, prefixLabel, contentLabel);

        return lineBox;
    }

    /**
     * 同步两个ScrollPane的滚动
     */
    private void synchronizeScroll() {
        if (leftScrollPane == null || rightScrollPane == null) return;

        leftScrollPane.vvalueProperty().addListener((obs, oldVal, newVal) -> {
            if (!isSyncing) {
                isSyncing = true;
                rightScrollPane.setVvalue(newVal.doubleValue());
                isSyncing = false;
            }
        });

        rightScrollPane.vvalueProperty().addListener((obs, oldVal, newVal) -> {
            if (!isSyncing) {
                isSyncing = true;
                leftScrollPane.setVvalue(newVal.doubleValue());
                isSyncing = false;
            }
        });

        leftScrollPane.hvalueProperty().addListener((obs, oldVal, newVal) -> {
            if (!isSyncing) {
                isSyncing = true;
                rightScrollPane.setHvalue(newVal.doubleValue());
                isSyncing = false;
            }
        });

        rightScrollPane.hvalueProperty().addListener((obs, oldVal, newVal) -> {
            if (!isSyncing) {
                isSyncing = true;
                leftScrollPane.setHvalue(newVal.doubleValue());
                isSyncing = false;
            }
        });
    }

    /**
     * 计算差异并对齐行
     */
    private DiffResult computeDiff(String oldContent, String newContent) {
        DiffResult result = new DiffResult();

        if (oldContent == null) oldContent = "";
        if (newContent == null) newContent = "";

        String[] oldLines = oldContent.split("\n", -1);
        String[] newLines = newContent.split("\n", -1);

        // 使用LCS算法计算差异
        int[][] lcs = computeLCS(oldLines, newLines);
        List<DiffLine> diffLines = backtrackLCS(lcs, oldLines, newLines);

        // 将差异结果分成左右两边
        int oldLineNum = 1;
        int newLineNum = 1;

        for (DiffLine diffLine : diffLines) {
            switch (diffLine.type) {
                case UNCHANGED:
                    result.oldLines.add(diffLine.content);
                    result.oldLineTypes.add(LineType.UNCHANGED);
                    result.oldLineNums.add(oldLineNum++);
                    result.newLines.add(diffLine.content);
                    result.newLineTypes.add(LineType.UNCHANGED);
                    result.newLineNums.add(newLineNum++);
                    break;
                case DELETED:
                    result.oldLines.add(diffLine.content);
                    result.oldLineTypes.add(LineType.DELETED);
                    result.oldLineNums.add(oldLineNum++);
                    result.newLines.add("");
                    result.newLineTypes.add(LineType.EMPTY);
                    result.newLineNums.add(null);
                    break;
                case ADDED:
                    result.oldLines.add("");
                    result.oldLineTypes.add(LineType.EMPTY);
                    result.oldLineNums.add(null);
                    result.newLines.add(diffLine.content);
                    result.newLineTypes.add(LineType.ADDED);
                    result.newLineNums.add(newLineNum++);
                    break;
            }
        }

        return result;
    }

    /**
     * 计算最长公共子序列（LCS）矩阵
     */
    private int[][] computeLCS(String[] oldLines, String[] newLines) {
        int m = oldLines.length;
        int n = newLines.length;
        int[][] lcs = new int[m + 1][n + 1];

        for (int i = 1; i <= m; i++) {
            for (int j = 1; j <= n; j++) {
                if (oldLines[i - 1].equals(newLines[j - 1])) {
                    lcs[i][j] = lcs[i - 1][j - 1] + 1;
                } else {
                    lcs[i][j] = Math.max(lcs[i - 1][j], lcs[i][j - 1]);
                }
            }
        }

        return lcs;
    }

    /**
     * 回溯LCS矩阵生成差异列表
     */
    private List<DiffLine> backtrackLCS(int[][] lcs, String[] oldLines, String[] newLines) {
        List<DiffLine> result = new ArrayList<>();
        int i = oldLines.length;
        int j = newLines.length;

        while (i > 0 || j > 0) {
            if (i > 0 && j > 0 && oldLines[i - 1].equals(newLines[j - 1])) {
                result.add(0, new DiffLine(DiffType.UNCHANGED, oldLines[i - 1]));
                i--;
                j--;
            } else if (j > 0 && (i == 0 || lcs[i][j - 1] >= lcs[i - 1][j])) {
                result.add(0, new DiffLine(DiffType.ADDED, newLines[j - 1]));
                j--;
            } else if (i > 0) {
                result.add(0, new DiffLine(DiffType.DELETED, oldLines[i - 1]));
                i--;
            }
        }

        return result;
    }

    // 内部类定义

    private enum DiffType {
        UNCHANGED, ADDED, DELETED
    }

    private enum LineType {
        UNCHANGED, ADDED, DELETED, EMPTY
    }

    private static class DiffLine {
        DiffType type;
        String content;

        DiffLine(DiffType type, String content) {
            this.type = type;
            this.content = content;
        }
    }

    private static class DiffResult {
        List<String> oldLines = new ArrayList<>();
        List<LineType> oldLineTypes = new ArrayList<>();
        List<Integer> oldLineNums = new ArrayList<>();
        List<String> newLines = new ArrayList<>();
        List<LineType> newLineTypes = new ArrayList<>();
        List<Integer> newLineNums = new ArrayList<>();
    }
}
