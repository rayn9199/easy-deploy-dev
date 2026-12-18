package com.easy.deploy.ui.mcp;

import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.easy.deploy.mcp.network.McpApi.*;
import com.easy.deploy.ui.component.common.*;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.DirectoryChooser;
import javafx.stage.Stage;
import javafx.util.StringConverter;

import java.io.File;
import java.util.*;
import java.util.stream.Collectors;

import static com.easy.deploy.ui.mcp.McpDialog.*;

final class McpClients {
    private final Stage owner;
    private final DesktopMcpService service;
    private final TableView<Client> clients = new TableView<>();
    private final Map<String, String> lastSeen = new HashMap<>();

    McpClients(Stage owner, DesktopMcpService service) {
        this.owner = owner;
        this.service = service;
    }

    Node content() {
        Button add = button("authorize", () -> {
            try {
                authorize();
            } catch (RuntimeException ex) {
                EasyToast.error(owner, text("error", ex.getMessage()));
            }
        });
        add.getStyleClass().add("primary");
        Button refresh = new Button(Messages.get("common.refresh"), EasyIcons.refresh());
        refresh.setOnAction(e -> refresh());
        Button revoke = button("revoke", this::revoke);
        revoke.disableProperty().bind(clients.getSelectionModel().selectedItemProperty().isNull());
        HBox actions = row(label(text("authorized"), "section-header"), space(), refresh, revoke, add);
        column(clients, "client", 185, McpClients::identity);
        column(clients, "role", 115, client -> text(client.role().name()));
        column(clients, "hosts", 110, client -> client.hostIds().stream().sorted()
                .map(id -> "#" + id).collect(Collectors.joining(", ")));
        column(clients, "remote", 155, client -> root(client.remoteRoot()));
        column(clients, "local", 155, client -> root(client.localRoot()));
        column(clients, "seen", 165, client -> lastSeen.computeIfAbsent(client.id(), id -> {
            String time = service.store().lastSeen(id);
            return time.isBlank() ? text("never") : time;
        }));
        EasyTableStyles.fitScrollableColumns(clients);
        clients.setPlaceholder(EasyEmptyState.create(text("noClients"), text("clientHint")));
        VBox.setVgrow(clients, Priority.ALWAYS);
        refresh();
        return new VBox(14, actions, clients, label(text("rotate"), "field-hint"));
    }

    // The same name can be used for multiple tokens. Match the ID shown in approvals and audit.
    private static String identity(Client client) {
        return client.name() + " [" + client.id().substring(0, 8) + "]";
    }

    private static String root(String path) {
        return path.isBlank() ? "—" : path;
    }

    private void refresh() {
        try {
            lastSeen.clear();
            clients.getItems().setAll(service.store().clients());
            clients.refresh();
        } catch (RuntimeException ex) {
            EasyToast.error(owner, text("error", ex.getMessage()));
        }
    }

    private void revoke() {
        Client client = clients.getSelectionModel().getSelectedItem();
        if (client == null || !EasyConfirmDialog.confirmDanger(owner, text("revoke"), identity(client),
                text("revokeHint"), text("revoke"))) return;
        try {
            service.store().revoke(client.id());
            refresh();
        } catch (RuntimeException ex) {
            EasyToast.error(owner, text("error", ex.getMessage()));
        }
    }

    private void authorize() {
        Stage dialog = window(owner, "authorize");
        TextField name = new TextField();
        name.setPromptText(text("nameHint"));
        ComboBox<Role> role = new ComboBox<>();
        role.getItems().setAll(Role.values());
        role.setConverter(new StringConverter<>() {
            @Override public String toString(Role value) { return value == null ? "" : text(value.name()); }
            @Override public Role fromString(String value) { throw new UnsupportedOperationException(); }
        });
        role.setValue(Role.READ_ONLY);
        role.setMinWidth(165);
        TextField remote = new TextField();
        remote.setPromptText("/srv/app");
        TextField local = new TextField();
        local.setPromptText(text("localHint"));
        HBox.setHgrow(local, Priority.ALWAYS);
        Button browse = button("browse", () -> {
            File directory = new DirectoryChooser().showDialog(dialog);
            if (directory != null) local.setText(directory.getAbsolutePath());
        });
        HBox localRoot = row(local, browse);
        Label roleHint = label("", "field-hint");
        boolean loopback = service.store().settings().local();
        Label localLabel = new Label(text("local"));
        Label sourceHint = label(text(loopback ? "sources" : "upload"), "field-hint");
        Runnable permissions = () -> {
            roleHint.setText(text(role.getValue().name() + "Hint"));
            boolean canDeploy = role.getValue() != Role.READ_ONLY;
            for (Node node : List.of(localLabel, localRoot, sourceHint)) {
                boolean visible = canDeploy && (loopback || node == sourceHint);
                node.setManaged(visible);
                node.setVisible(visible);
            }
            localRoot.setDisable(!loopback || !canDeploy || remote.getText().isBlank());
        };
        role.valueProperty().addListener((obs, old, value) -> permissions.run());
        remote.textProperty().addListener((obs, old, value) -> permissions.run());
        permissions.run();

        Set<Integer> selected = new TreeSet<>();
        VBox choices = new VBox(8);
        for (HostServerConfig host : service.hosts()) {
            CheckBox box = new CheckBox("#" + host.getId() + "   " + Objects.toString(host.getDisplayName(), "")
                    + "   " + Objects.toString(host.getEnv(), "") + "   " + Objects.toString(host.getIp(), ""));
            box.setMnemonicParsing(false);
            box.setWrapText(true);
            box.setOnAction(event -> {
                if (box.isSelected()) selected.add(host.getId());
                else selected.remove(host.getId());
            });
            choices.getChildren().add(box);
        }
        boolean empty = choices.getChildren().isEmpty();
        if (empty) choices.getChildren().add(label(text("noHosts"), "field-hint"));
        ScrollPane hosts = scroll(choices);
        hosts.setPrefHeight(115);
        hosts.getStyleClass().add("mcp-hosts");
        GridPane fields = grid();
        fields.getStyleClass().add("mcp-form");
        fields.addRow(0, new Label(text("client")), name);
        fields.addRow(1, new Label(text("role")), row(role, roleHint));
        fields.addRow(2, new Label(text("hosts")), hosts);
        fields.addRow(3, new Label(text("remote")), remote);
        fields.add(label(text("remoteHint"), "field-hint"), 1, 4);
        fields.addRow(5, localLabel, localRoot);
        fields.add(sourceHint, 1, 6);
        Label error = label("", "text-error");
        error.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(error, Priority.ALWAYS);
        Button issue = button("issue", () -> {
            if (name.getText().isBlank() || selected.isEmpty()) {
                error.setText(text("missingScope"));
                return;
            }
            Issued issued;
            try {
                issued = service.store().issue(name.getText().strip(), role.getValue(), selected,
                        localRoot.isDisabled() ? "" : local.getText().strip(), remote.getText().strip());
            } catch (RuntimeException ex) {
                error.setText(text("error", ex.getMessage()));
                return;
            }
            dialog.close();
            refresh();
            try {
                credentials(issued);
            } catch (RuntimeException ex) {
                EasyToast.error(owner, text("credentialsFailed", identity(issued.client())));
            }
        });
        issue.setDisable(empty);
        issue.getStyleClass().add("primary");
        Button cancel = new Button(Messages.get("common.cancel"));
        cancel.setCancelButton(true);
        cancel.setOnAction(event -> dialog.close());
        ScrollPane scroll = scroll(fields);
        VBox.setVgrow(scroll, Priority.ALWAYS);
        VBox content = new VBox(14, scroll, row(error, cancel, issue));
        content.getStyleClass().add("mcp-panel");
        install(dialog, content, 705, 495);
        dialog.showAndWait();
    }

    private void credentials(Issued issued) {
        Stage dialog = window(owner, "credentials");
        Label warning = label(text("once", identity(issued.client())), "text-warning");
        warning.setGraphic(EasyIcons.warning());
        String config = service.config(issued.client(), issued.token());
        TextArea json = new TextArea(config);
        json.setEditable(false);
        json.setWrapText(true);
        json.getStyleClass().add("mono");
        VBox.setVgrow(json, Priority.ALWAYS);
        Button token = button("copyToken", () -> copy(dialog, issued.token()));
        Button copyJson = button("copyJson", () -> copy(dialog, config));
        copyJson.setGraphic(EasyIcons.copy());
        Button done = new Button(Messages.get("common.close"));
        done.setOnAction(event -> dialog.close());
        done.getStyleClass().add("primary");
        VBox content = new VBox(14, warning, label(text("config"), "section-header"),
                json, row(token, copyJson, space(), done));
        content.getStyleClass().add("mcp-panel");
        install(dialog, content, 655, 330);
        dialog.showAndWait();
    }
}
