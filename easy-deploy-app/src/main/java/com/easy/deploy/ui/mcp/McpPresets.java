package com.easy.deploy.ui.mcp;

import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.easy.deploy.mcp.network.McpApi.Profile;
import com.easy.deploy.ui.component.common.*;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Stage;
import javafx.util.StringConverter;

import java.util.List;

import static com.easy.deploy.ui.mcp.McpDialog.*;

final class McpPresets {
    private final Stage owner;
    private final DesktopMcpService service;
    private final TableView<Profile> table = new TableView<>();

    McpPresets(Stage owner, DesktopMcpService service) {
        this.owner = owner;
        this.service = service;
    }

    Node content() {
        Button add = button("addPreset", () -> edit(null));
        add.getStyleClass().add("primary");
        Button edit = new Button(Messages.get("common.edit"), EasyIcons.edit());
        Button delete = new Button(Messages.get("common.delete"), EasyIcons.trash());
        edit.disableProperty().bind(table.getSelectionModel().selectedItemProperty().isNull());
        delete.disableProperty().bind(table.getSelectionModel().selectedItemProperty().isNull());
        edit.setOnAction(event -> edit(table.getSelectionModel().getSelectedItem()));
        delete.setOnAction(event -> delete());
        column(table, "presetName", 150, Profile::name);
        column(table, "host", 77, profile -> "#" + profile.hostId());
        column(table, "directory", 160, Profile::remoteDir);
        column(table, "unit", 122, Profile::service);
        column(table, "healthUrl", 160, Profile::healthUrl);
        column(table, "hotReload", 145, Profile::hotReload);
        EasyTableStyles.fitScrollableColumns(table);
        table.setPlaceholder(EasyEmptyState.create(text("noPresets"), text("presetHint")));
        VBox.setVgrow(table, Priority.ALWAYS);
        reload();
        return new VBox(14, row(label(text("presets"), "section-header"), space(), delete, edit, add),
                table, label(text("presetScope"), "field-hint"));
    }

    private void reload() {
        try {
            table.getItems().setAll(service.store().profiles());
        } catch (RuntimeException ex) {
            EasyToast.error(owner, text("error", ex.getMessage()));
        }
    }

    private void delete() {
        Profile profile = table.getSelectionModel().getSelectedItem();
        if (profile == null || !EasyConfirmDialog.confirmDanger(owner, text("deletePreset"), profile.name(),
                text("deleteHint"), Messages.get("common.delete"))) return;
        try {
            service.store().deleteProfile(profile.name());
            reload();
        } catch (RuntimeException ex) {
            EasyToast.error(owner, text("error", ex.getMessage()));
        }
    }

    private void edit(Profile current) {
        Stage dialog = window(owner, current == null ? "addPreset" : "editPreset");
        TextField name = new TextField();
        ComboBox<HostServerConfig> host = new ComboBox<>();
        host.setMaxWidth(Double.MAX_VALUE);
        host.setConverter(new StringConverter<>() {
            @Override public String toString(HostServerConfig value) {
                return value == null ? "" : McpClients.hostLabel(value);
            }
            @Override public HostServerConfig fromString(String value) { throw new UnsupportedOperationException(); }
        });
        try {
            host.getItems().setAll(service.hosts());
        } catch (RuntimeException ex) {
            EasyToast.error(owner, text("error", ex.getMessage()));
            return;
        }
        TextField directory = new TextField();
        directory.setPromptText("/srv/app");
        TextField url = new TextField();
        url.setPromptText("https://example.org/health");
        TextField unit = new TextField();
        unit.setPromptText("example.service");
        TextField script = new TextField();
        script.setPromptText("/opt/tools/retransform.sh");
        if (current != null) {
            name.setText(current.name());
            name.setEditable(false);
            host.getItems().stream().filter(item -> item.getId() == current.hostId()).findFirst().ifPresent(host::setValue);
            directory.setText(current.remoteDir());
            url.setText(current.healthUrl());
            unit.setText(current.service());
            script.setText(current.hotReload());
        }
        GridPane fields = grid();
        fields.getStyleClass().add("mcp-form");
        fields.addRow(0, new Label(text("presetName")), name);
        fields.addRow(1, new Label(text("host")), host);
        fields.add(label(text("optionalFields"), "field-hint"), 1, 2);
        fields.addRow(3, new Label(text("directory")), directory);
        fields.addRow(4, new Label(text("healthUrl")), url);
        fields.add(label(text("urlHint"), "field-hint"), 1, 5);
        fields.addRow(6, new Label(text("unit")), unit);
        fields.addRow(7, new Label(text("hotReload")), script);
        fields.add(label(text("scriptHint"), "field-hint"), 1, 8);
        Label error = label("", "text-error");
        error.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(error, Priority.ALWAYS);
        Button save = new Button(Messages.get("common.save"));
        save.getStyleClass().add("primary");
        save.setOnAction(event -> {
            String key = name.getText().strip();
            if (key.isEmpty() || host.getValue() == null ||
                    List.of(directory, url, unit, script).stream().allMatch(field -> field.getText().isBlank())) {
                error.setText(text("missingPreset"));
                return;
            }
            try {
                if (current == null && service.store().profiles().stream().anyMatch(profile -> profile.name().equals(key))) {
                    error.setText(text("duplicatePreset"));
                    return;
                }
                service.store().saveProfile(new Profile(key, host.getValue().getId(), directory.getText().strip(),
                        url.getText().strip(), unit.getText().strip(), script.getText().strip()));
                dialog.close();
                reload();
            } catch (RuntimeException ex) {
                error.setText(text("error", ex.getMessage()));
            }
        });
        Button cancel = new Button(Messages.get("common.cancel"));
        cancel.setCancelButton(true);
        cancel.setOnAction(event -> dialog.close());
        ScrollPane scroll = scroll(fields);
        VBox.setVgrow(scroll, Priority.ALWAYS);
        VBox content = new VBox(14, scroll, row(error, cancel, save));
        content.getStyleClass().add("mcp-panel");
        install(dialog, content, 680, 535);
        dialog.showAndWait();
    }
}
