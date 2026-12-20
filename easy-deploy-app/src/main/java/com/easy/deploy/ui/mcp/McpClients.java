package com.easy.deploy.ui.mcp;

import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.easy.deploy.mcp.network.McpApi.*;
import com.easy.deploy.mcp.network.WorkflowCatalog;
import com.easy.deploy.ui.component.common.*;
import javafx.concurrent.Task;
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
                authorize(WorkflowCatalog.repositories());
            } catch (RuntimeException ex) {
                EasyToast.error(owner, text("error", ex.getMessage()));
            }
        });
        add.getStyleClass().add("primary");
        Button refresh = new Button(Messages.get("common.refresh"), EasyIcons.refresh());
        refresh.setOnAction(e -> refresh());
        Button revoke = button("revoke", this::revoke);
        revoke.disableProperty().bind(clients.getSelectionModel().selectedItemProperty().isNull());
        Button inspect = button("inspect", this::inspect);
        inspect.disableProperty().bind(clients.getSelectionModel().selectedItemProperty().isNull());
        HBox actions = row(label(text("authorized"), "section-header"), space(), refresh, inspect, revoke, add);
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

    private void inspect() {
        Client client = clients.getSelectionModel().getSelectedItem();
        if (client == null) return;
        Stage dialog = window(owner, "inspect");
        GridPane grid = grid();
        grid.getStyleClass().add("mcp-form");
        grid.addRow(0, new Label(text("client")), label(identity(client), "mono"));
        grid.addRow(1, new Label(text("role")), new Label(text(client.role().name())));
        grid.addRow(2, new Label(text("hosts")), label(client.hostIds().stream().sorted()
                .map(id -> "#" + id).collect(Collectors.joining(", ")), "mono"));
        grid.addRow(3, new Label(text("environments")), label(client.environments().isEmpty()
                ? text("allEnvs") : String.join(", ", new TreeSet<>(client.environments())), "mono"));
        grid.addRow(4, new Label(text("remote")), label(root(client.remoteRoot()), "mono"));
        grid.addRow(5, new Label(text("local")), label(root(client.localRoot()), "mono"));
        grid.addRow(6, new Label(text("repositories")), label(root(String.join("\n", new TreeSet<>(client.repositories()))), "mono"));
        grid.addRow(7, new Label(text("permissions")), label(String.join(", ", new TreeSet<>(client.permissions())), "mono"));
        ScrollPane content = scroll(grid);
        content.getStyleClass().add("mcp-panel");
        install(dialog, content, 675, 410);
        dialog.showAndWait();
    }

    static String hostLabel(HostServerConfig host) {
        return "#" + host.getId() + "   " + Objects.toString(host.getDisplayName(), "")
                + "   " + Objects.toString(host.getEnv(), "") + "   " + Objects.toString(host.getIp(), "");
    }

    private static CheckBox check(String name) {
        CheckBox box = new CheckBox(name);
        box.setMnemonicParsing(false);
        box.setWrapText(true);
        return box;
    }

    private static <T> Set<T> checked(Map<T, CheckBox> boxes) {
        return boxes.entrySet().stream().filter(entry -> entry.getValue().isSelected())
                .map(Map.Entry::getKey).collect(Collectors.toSet());
    }

    private static void tools(Role role, GridPane pane, Map<String, CheckBox> boxes) {
        pane.getChildren().clear();
        boxes.clear();
        Set<String> defaults = WorkflowCatalog.legacy(role);
        for (String permission : WorkflowCatalog.permissions(role)) {
            CheckBox box = check(permission);
            box.setSelected(defaults.contains(permission));
            int index = boxes.size();
            pane.add(box, index % 3, index / 3);
            boxes.put(permission, box);
        }
        CheckBox status = boxes.get("get_task_status");
        Runnable sync = () -> {
            boolean required = checked(boxes).stream().anyMatch(WorkflowCatalog::requiresTaskStatus);
            if (required) status.setSelected(true);
            status.setDisable(required);
        };
        boxes.values().forEach(box -> box.setOnAction(event -> sync.run()));
        sync.run();
    }

    void authorize(List<String> availableRepositories) {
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

        Map<Integer, CheckBox> hostBoxes = new LinkedHashMap<>();
        Map<String, CheckBox> environments = new TreeMap<>();
        List<HostServerConfig> servers = service.hosts();
        VBox choices = new VBox(8);
        for (HostServerConfig server : servers) {
            String env = server.getEnv();
            if (env != null && !env.isBlank()) environments.computeIfAbsent(env, McpClients::check);
            CheckBox box = check(hostLabel(server));
            hostBoxes.put(server.getId(), box);
            choices.getChildren().add(box);
        }
        FlowPane filters = new FlowPane(16, 8);
        filters.getChildren().addAll(environments.values());
        environments.values().forEach(box -> box.setOnAction(event -> {
            Set<String> selected = checked(environments);
            for (HostServerConfig server : servers) {
                CheckBox host = hostBoxes.get(server.getId());
                host.setDisable(!selected.isEmpty() && !selected.contains(server.getEnv()));
                if (host.isDisabled()) host.setSelected(false);
            }
        }));
        if (servers.isEmpty()) choices.getChildren().add(label(text("noHosts"), "field-hint"));
        ScrollPane hosts = scroll(choices);
        hosts.setPrefHeight(115);
        hosts.getStyleClass().add("mcp-hosts");
        GridPane fields = grid();
        fields.getStyleClass().add("mcp-form");
        if (!environments.isEmpty()) {
            fields.addRow(0, new Label(text("environments")), filters);
            fields.add(label(text("envHint"), "field-hint"), 1, 1);
        }
        fields.addRow(2, new Label(text("hosts")), hosts);
        fields.addRow(3, new Label(text("remote")), remote);
        fields.add(label(text("remoteHint"), "field-hint"), 1, 4);
        fields.addRow(5, localLabel, localRoot);
        fields.add(sourceHint, 1, 6);

        Map<String, CheckBox> repos = new LinkedHashMap<>();
        VBox repoList = new VBox(12, label(text("repoHint"), "field-hint"));
        for (String path : availableRepositories) {
            CheckBox box = check(path);
            repos.put(path, box);
            repoList.getChildren().add(box);
        }
        if (repos.isEmpty()) repoList.getChildren().add(label(text("noRepos"), "field-hint"));
        Map<String, CheckBox> toolBoxes = new LinkedHashMap<>();
        GridPane toolList = grid();
        toolList.getColumnConstraints().clear();
        for (int i = 0; i < 3; i++) {
            ColumnConstraints col = new ColumnConstraints();
            col.setPercentWidth(100.0 / 3);
            toolList.getColumnConstraints().add(col);
        }
        tools(role.getValue(), toolList, toolBoxes);
        role.valueProperty().addListener((obs, old, value) -> tools(value, toolList, toolBoxes));
        TabPane scopes = new TabPane(tab("hosts", EasyIcons.server(), scroll(fields)),
                tab("repositories", EasyIcons.branch(), scroll(repoList)),
                tab("permissions", EasyIcons.key(), scroll(new VBox(14, label(text("toolHint"), "field-hint"), toolList))));
        scopes.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        VBox.setVgrow(scopes, Priority.ALWAYS);
        GridPane identity = grid();
        identity.addRow(0, new Label(text("client")), name);
        identity.addRow(1, new Label(text("role")), row(role, roleHint));
        Label error = label("", "text-error");
        error.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(error, Priority.ALWAYS);
        VBox content = new VBox(14);
        Button issue = new Button(text("issue"));
        issue.setMinWidth(Region.USE_PREF_SIZE);
        issue.setOnAction(event -> {
            Set<Integer> selected = checked(hostBoxes);
            Set<String> repositories = checked(repos);
            Set<String> tools = checked(toolBoxes);
            if (name.getText().isBlank() || (selected.isEmpty() && repositories.isEmpty()) || tools.isEmpty()) {
                error.setText(text("missingScope"));
                return;
            }
            String clientName = name.getText().strip();
            Role selectedRole = role.getValue();
            String localPath = localRoot.isDisabled() ? "" : local.getText().strip();
            String remotePath = remote.getText().strip();
            Set<String> envs = checked(environments);
            // Capture all JavaFX values before path checks, token generation and SQLite work.
            var task = new Task<Issued>() {
                private String config;

                @Override protected Issued call() {
                    Issued issued = service.store().issue(clientName, selectedRole, selected,
                            localPath, remotePath, tools, repositories, envs);
                    try {
                        config = service.config(issued.client(), issued.token());
                        return issued;
                    } catch (RuntimeException failure) {
                        service.store().revoke(issued.client().id());
                        throw failure;
                    }
                }
            };
            task.setOnFailed(failed -> {
                content.setDisable(false);
                issue.setText(text("issue"));
                error.setText(text("error", task.getException().getMessage()));
            });
            task.setOnSucceeded(completed -> {
                Issued issued = task.getValue();
                if (!dialog.isShowing()) {
                    Thread.ofPlatform().daemon().start(() -> service.store().revoke(issued.client().id()));
                    return;
                }
                content.setDisable(false);
                try {
                    credentials(dialog, content, issued, task.config);
                } catch (RuntimeException failure) {
                    dialog.close();
                    EasyToast.error(owner, text("credentialsFailed", identity(issued.client())));
                }
                lastSeen.put(issued.client().id(), text("never"));
                clients.getItems().add(0, issued.client());
                clients.sort();
            });
            error.setText("");
            content.setDisable(true);
            issue.setText(text("issuing"));
            Thread.ofPlatform().daemon().name("mcp-issue-token").start(task);
        });
        issue.setDisable(servers.isEmpty() && repos.isEmpty());
        issue.getStyleClass().add("primary");
        Button cancel = new Button(Messages.get("common.cancel"));
        cancel.setCancelButton(true);
        cancel.setOnAction(event -> dialog.close());
        content.getChildren().setAll(identity, scopes, row(error, cancel, issue));
        content.getStyleClass().add("mcp-panel");
        install(dialog, content, 815, 610);
        dialog.show();
    }

    // Reuse the modal stage so that focus never passes through the disabled owner.
    private void credentials(Stage dialog, VBox content, Issued issued, String config) {
        Label warning = label(text("once", identity(issued.client())), "text-warning");
        warning.setGraphic(EasyIcons.warning());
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
        done.setCancelButton(true);
        dialog.setTitle(text("credentials"));
        content.getChildren().setAll(warning, label(text("config"), "section-header"),
                json, row(token, copyJson, space(), done));
        dialog.setOnHidden(event -> {
            json.clear();
            content.getChildren().clear();
        });
        copyJson.requestFocus();
    }
}
