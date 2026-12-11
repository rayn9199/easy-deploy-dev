package com.easy.deploy.ui.deploy;

import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.easy.deploy.ui.component.common.EasyIcons;
import com.easy.deploy.ui.theme.EasyTheme;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.SVGPath;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.stage.Window;

import java.util.stream.Collectors;

/**
 * 发布前的最终确认弹窗（设计：720×680）：
 * 标题 + 环境标签、摘要卡片（文件数 → 服务器数 + 部署根目录）、发布文件清单、
 * 目标服务器清单、影响范围核对（备份/增量同步/钩子）、快照说明、底部操作栏。
 */
public final class DeploymentConfirmDialog {

    private DeploymentConfirmDialog() {
    }

    /**
     * 弹出部署确认窗口。
     *
     * @return true 表示用户确认发布
     */
    public static boolean confirm(Window owner, DeploymentPlan plan) {
        Stage dialog = new Stage();
        dialog.setTitle(Messages.get("deploy.confirm.title"));
        dialog.initModality(Modality.WINDOW_MODAL);
        dialog.initOwner(owner);
        dialog.initStyle(StageStyle.UNDECORATED);

        // 标题 + 环境标签
        Label title = new Label(Messages.get("deploy.confirm.title"));
        title.getStyleClass().add("section-header");
        Label envTag = new Label(plan.getEnvironment() != null && !plan.getEnvironment().isBlank()
                ? plan.getEnvironment() + " " + Messages.get("deploy.confirm.envSuffix") : "");
        envTag.getStyleClass().addAll("tag", "branch");
        Region headerSpacer = new Region();
        HBox.setHgrow(headerSpacer, Priority.ALWAYS);
        HBox header = new HBox(10, title, headerSpacer, envTag);
        header.setAlignment(Pos.CENTER_LEFT);
        header.getStyleClass().add("confirmation-header");

        // 摘要卡片：N 个文件 → N 台服务器 + 部署根目录
        Label summaryText = new Label(Messages.get("deploy.confirm.summaryLine",
                plan.getFiles().size(), plan.getTargets().size()));
        summaryText.getStyleClass().add("confirmation-summary-title");
        Label rootLabel = new Label(Messages.get("deploy.confirm.deployRoot", deployRootOf(plan)));
        rootLabel.getStyleClass().addAll("mono", "field-hint");
        VBox summaryBox = new VBox(8, summaryText, rootLabel);
        summaryBox.getStyleClass().add("confirmation-summary");
        summaryBox.setMinHeight(84);
        summaryBox.setPrefHeight(84);
        summaryBox.setMaxHeight(84);

        // 发布文件清单
        Label filesTitle = new Label(Messages.get("deploy.confirm.filesSection"));
        filesTitle.getStyleClass().add("section-count");
        VBox.setMargin(filesTitle, new Insets(24, 0, 0, 0));
        ListView<String> fileList = new ListView<>();
        fileList.getItems().addAll(plan.getFiles().stream()
                .map(file -> "M  " + (file.getRemoteFilePath() != null ? file.getRemoteFilePath()
                        : file.getLocalBinaryFileAbsPath()))
                .collect(Collectors.toList()));
        fileList.getStyleClass().addAll("mono", "confirmation-list");
        fileList.setPrefHeight(Math.min(130, Math.max(52, plan.getFiles().size() * 26)));

        // 目标服务器清单
        Label targetsTitle = new Label(Messages.get("deploy.confirm.targetsSection"));
        targetsTitle.getStyleClass().add("section-count");
        VBox.setMargin(targetsTitle, new Insets(16, 0, 0, 0));
        VBox targetList = new VBox(6);
        for (DeploymentPlan.PlannedHost target : plan.getTargets()) {
            HostServerConfig host = target.host();
            SVGPath check = EasyIcons.check();
            check.setStroke(Color.web("#0F766E"));
            check.setScaleX(0.6);
            check.setScaleY(0.6);
            String name = host.getDisplayName() != null && !host.getDisplayName().isBlank()
                    ? host.getDisplayName() : host.getIp();
            Label nameLabel = new Label(name);
            Label addressLabel = new Label(host.getIp() + ":" + host.getPort());
            addressLabel.getStyleClass().addAll("mono", "field-hint");
            Label channelTag = new Label(host.isAgentChannel() ? "Agent" : "SFTP");
            channelTag.getStyleClass().add("section-count");
            Region rowSpacer = new Region();
            HBox.setHgrow(rowSpacer, Priority.ALWAYS);
            HBox row = new HBox(8, check, nameLabel, addressLabel, rowSpacer, channelTag);
            row.setAlignment(Pos.CENTER_LEFT);
            targetList.getChildren().add(row);
        }

        // 影响范围核对：备份 / 增量同步 / 钩子
        Label backupLine = checkLine(Messages.get("deploy.confirm.checklist.backup"), true);
        boolean allIncremental = plan.getTargets().stream().allMatch(target -> target.incrementalSync());
        Label incrementalLine = checkLine(allIncremental
                ? Messages.get("deploy.confirm.checklist.incrementalAll", plan.getTargets().size())
                : Messages.get("deploy.confirm.checklist.incrementalPartial"), allIncremental);
        boolean anyHooks = plan.getTargets().stream().anyMatch(DeploymentPlan.PlannedHost::hooksConfigured);
        Label hookLine = anyHooks
                ? checkLine(Messages.get("deploy.confirm.checklist.hooks"), false)
                : checkLine(Messages.get("deploy.confirm.checklist.noHooks"), true);
        VBox checklist = new VBox(12, backupLine, incrementalLine, hookLine);
        checklist.getStyleClass().add("confirmation-checklist");
        checklist.setMinHeight(112);
        VBox.setMargin(checklist, new Insets(32, 0, 0, 0));

        // 快照说明与快捷键
        Label snapshotNote = new Label(Messages.get("deploy.confirm.snapshotNote"));
        snapshotNote.getStyleClass().add("field-hint");
        snapshotNote.setWrapText(true);
        Label escNote = new Label(Messages.get("deploy.confirm.escNote"));
        escNote.getStyleClass().add("field-hint");

        // 底部操作栏：取消（次按钮） / 确认发布到 N 台（主按钮）
        boolean[] confirmed = {false};
        Button confirmButton = new Button(Messages.get("deploy.confirm.confirmTo", plan.getTargets().size()));
        confirmButton.getStyleClass().add(EasyTheme.BTN_PRIMARY);
        Button cancelButton = new Button(Messages.get("common.cancel"));
        cancelButton.getStyleClass().add(EasyTheme.BTN_SECONDARY);
        cancelButton.setDefaultButton(true);
        cancelButton.setCancelButton(true);
        confirmButton.setOnAction(event -> {
            confirmed[0] = true;
            dialog.close();
        });
        cancelButton.setOnAction(event -> dialog.close());
        Region actionSpacer = new Region();
        HBox.setHgrow(actionSpacer, Priority.ALWAYS);
        HBox actions = new HBox(10, actionSpacer, cancelButton, confirmButton);
        actions.setAlignment(Pos.CENTER_RIGHT);
        actions.getStyleClass().add("confirmation-actions");
        VBox.setMargin(actions, new Insets(20, 0, 0, 0));
        Region flexibleSpacer = new Region();
        VBox.setVgrow(flexibleSpacer, Priority.ALWAYS);

        VBox content = new VBox(8, header, summaryBox, filesTitle, fileList, targetsTitle, targetList,
                checklist, flexibleSpacer, snapshotNote, escNote, actions);
        content.setPadding(new Insets(24));
        content.getStyleClass().add("dialog-root");

        ScrollPane scrollPane = new ScrollPane(content);
        scrollPane.setFitToWidth(true);
        scrollPane.getStyleClass().add("details-scroll");
        content.minHeightProperty().bind(scrollPane.heightProperty().subtract(2));

        Scene scene = new Scene(scrollPane, 720, 680);
        EasyTheme.apply(scene);
        dialog.setScene(scene);
        dialog.showAndWait();
        return confirmed[0];
    }

    private static Label checkLine(String text, boolean positive) {
        Label label = new Label((positive ? "✓ " : "⚠ ") + text);
        label.getStyleClass().add("field-hint");
        label.getStyleClass().add(positive ? "text-success" : "text-warning");
        label.setWrapText(true);
        return label;
    }

    /** 所有目标一致的部署根目录；不一致时显示占位符 */
    private static String deployRootOf(DeploymentPlan plan) {
        String first = plan.getTargets().isEmpty() ? null : plan.getTargets().get(0).host().getBaseDir();
        boolean uniform = plan.getTargets().stream()
                .allMatch(target -> java.util.Objects.equals(
                        target.host().getBaseDir(), plan.getTargets().get(0).host().getBaseDir()));
        return uniform && first != null ? first : "-";
    }
}
