package com.easy.deploy.ui.deploy;

import com.easy.deploy.core.deploy.bean.EasyDeployFile;
import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.easy.deploy.ui.component.common.EasyIcons;
import com.easy.deploy.ui.component.common.WindowChrome;
import com.easy.deploy.ui.theme.EasyTheme;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;

/** Review the actual artifacts and each destination before dispatching the snapshot. */
public final class DeploymentConfirmDialog {
    private DeploymentConfirmDialog() { }

    public static boolean confirm(Window owner, DeploymentPlan plan) {
        Stage dialog = new Stage();
        dialog.setTitle(Messages.get("deploy.confirm.title"));
        dialog.initModality(Modality.WINDOW_MODAL);
        dialog.initOwner(owner);

        Label title = new Label(dialog.getTitle(), EasyIcons.upload());
        title.getStyleClass().add("section-header");
        Label environment = new Label(plan.getEnvironment());
        environment.getStyleClass().addAll("tag", "info");
        environment.setTooltip(new Tooltip(plan.getEnvironment()));
        HBox header = new HBox(12, title, spacer(), environment);
        header.setAlignment(Pos.CENTER_LEFT);
        header.getStyleClass().add("dialog-header");

        Label counts = new Label(Messages.get("deploy.confirm.summaryLine",
                plan.getFiles().size(), plan.getTargets().size()));
        counts.getStyleClass().add("confirmation-summary-title");
        Label repo = new Label(plan.getRepoId(), EasyIcons.branch());
        repo.setTooltip(new Tooltip(plan.getRepoRoot()));
        repo.getStyleClass().add("field-hint");
        HBox summary = new HBox(12, counts, spacer(), repo);
        summary.setAlignment(Pos.CENTER_LEFT);
        summary.getStyleClass().add("confirmation-summary");

        ListView<EasyDeployFile> files = new ListView<>();
        files.getItems().setAll(plan.getFiles());
        files.setCellFactory(view -> new ListCell<>() {
            @Override
            protected void updateItem(EasyDeployFile file, boolean empty) {
                super.updateItem(file, empty);
                String path = empty || file == null ? null : file.getRemoteFilePath() == null
                        ? file.getLocalBinaryFileAbsPath() : file.getRemoteFilePath();
                setText(path);
                setGraphic(path == null ? null : EasyIcons.file());
                setTooltip(path == null ? null : new Tooltip(path));
            }
        });
        files.getStyleClass().addAll("mono", "confirmation-list");
        files.setFixedCellSize(30);
        files.setPrefHeight(Math.min(4, Math.max(1, plan.getFiles().size())) * 30 + 14);
        files.setMinHeight(Region.USE_PREF_SIZE);

        VBox targets = new VBox(8);
        for (DeploymentPlan.PlannedHost target : plan.getTargets()) {
            targets.getChildren().add(targetRow(target.host()));
        }
        boolean incremental = plan.getTargets().stream().allMatch(DeploymentPlan.PlannedHost::incrementalSync);
        boolean hooks = plan.getTargets().stream().anyMatch(DeploymentPlan.PlannedHost::hooksConfigured);
        VBox checklist = new VBox(7,
                checkLine(Messages.get("deploy.confirm.checklist.backup"), true),
                checkLine(incremental ? Messages.get("deploy.confirm.checklist.incrementalAll", plan.getTargets().size())
                        : Messages.get("deploy.confirm.checklist.incrementalPartial"), incremental),
                checkLine(Messages.get(hooks ? "deploy.confirm.checklist.hooks" : "deploy.confirm.checklist.noHooks"), !hooks));
        checklist.getStyleClass().add("confirmation-checklist");
        VBox.setMargin(checklist, new Insets(8, 0, 0, 0));
        Label note = new Label(Messages.get("deploy.confirm.snapshotNote"));
        note.getStyleClass().add("field-hint");
        note.setWrapText(true);
        VBox content = new VBox(10, summary, heading("deploy.confirm.filesSection"), files,
                heading("deploy.confirm.targetsSection"), targets, checklist, note);
        content.setPadding(new Insets(18, 22, 16, 22));
        ScrollPane scroll = new ScrollPane(content);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.getStyleClass().add("details-scroll");

        boolean[] confirmed = {false};
        Button confirm = new Button(Messages.get("deploy.confirm.confirmTo", plan.getTargets().size()));
        confirm.getStyleClass().add(EasyTheme.BTN_PRIMARY);
        Button cancel = new Button(Messages.get("common.cancel"));
        cancel.setDefaultButton(true);
        cancel.setCancelButton(true);
        cancel.setOnAction(event -> dialog.close());
        confirm.setOnAction(event -> {
            confirmed[0] = true;
            dialog.close();
        });
        Label escape = new Label(Messages.get("deploy.confirm.escNote"));
        escape.getStyleClass().add("field-hint");
        HBox actions = new HBox(10, escape, spacer(), cancel, confirm);
        actions.setAlignment(Pos.CENTER_RIGHT);
        actions.getStyleClass().add("dialog-footer");

        BorderPane root = new BorderPane(scroll, header, null, actions, null);
        root.getStyleClass().addAll("dialog-root", "review");
        WindowChrome.install(dialog, root, header, 688, Math.min(656, owner.getHeight() - 32));
        dialog.setOnShown(event -> cancel.requestFocus());
        dialog.showAndWait();
        return confirmed[0];
    }

    private static HBox targetRow(HostServerConfig host) {
        String address = host.isAgentChannel() ? host.getAgentId() : host.getIp() + ":" + host.getPort();
        String name = host.getDisplayName();
        Label identity = new Label(name == null || name.isBlank() ? address : name + "   ·   " + address);
        Label root = new Label(host.getBaseDir());
        root.setWrapText(true);
        root.getStyleClass().add("field-hint");
        VBox location = new VBox(2, identity, root);
        HBox.setHgrow(location, Priority.ALWAYS);
        location.setMinWidth(0);
        identity.setWrapText(true);
        Label channel = new Label(host.isAgentChannel() ? "Agent" : "SFTP");
        channel.getStyleClass().addAll("tag", host.isAgentChannel() ? "info" : "neutral");
        channel.setMinWidth(Region.USE_PREF_SIZE);
        HBox row = new HBox(12, EasyIcons.server(), location, channel);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("review-server");
        return row;
    }

    private static Region spacer() {
        Region space = new Region();
        HBox.setHgrow(space, Priority.ALWAYS);
        return space;
    }

    private static Label heading(String key) {
        Label label = new Label(Messages.get(key));
        label.getStyleClass().add("form-section");
        VBox.setMargin(label, new Insets(6, 0, 0, 0));
        return label;
    }

    private static Label checkLine(String text, boolean positive) {
        Label label = new Label(text, positive ? EasyIcons.check() : EasyIcons.warning());
        label.getStyleClass().add(positive ? "text-success" : "text-warning");
        label.setWrapText(true);
        return label;
    }
}
