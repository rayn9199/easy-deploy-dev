package com.easy.deploy.ui.component.menu.host;

import com.easy.deploy.ui.theme.EasyTheme;

import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.core.reader.beans.config.EasyHostHookConfig;
import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.easy.deploy.core.reader.manager.MultiEnvManager;
import com.easy.deploy.core.reader.security.RSAUtils;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Control;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.RadioButton;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.TextFormatter;
import javafx.scene.control.TitledPane;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.WindowEvent;
import javafx.util.converter.IntegerStringConverter;

import java.io.File;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.IntConsumer;

class HostEditDialog {
    private final Stage ownerStage;
    private final Stage parentStage;
    private final MultiEnvManager multiEnvManager;
    private final HostHookConfigStore hookConfigStore;
    private final IntConsumer savedCallback;

    HostEditDialog(Stage ownerStage, Stage parentStage, MultiEnvManager multiEnvManager,
                   HostHookConfigStore hookConfigStore, IntConsumer savedCallback) {
        this.ownerStage = ownerStage;
        this.parentStage = parentStage;
        this.multiEnvManager = multiEnvManager;
        this.hookConfigStore = hookConfigStore;
        this.savedCallback = savedCallback;
    }

    void popupHostPan(boolean isEdit, HostServerConfig selectedHost, String title, boolean noGroups) {
        if (!isEdit && (title == null || title.isBlank())) {
            EasyHostSettingMenu.showAlert(parentStage, Alert.AlertType.WARNING, Messages.get("common.tip"),
                    noGroups ? Messages.get("host.validate.noGroupYet") : Messages.get("host.validate.noGroup"));
            return;
        }
        if (isEdit && selectedHost == null) {
            EasyHostSettingMenu.showAlert(parentStage, Alert.AlertType.WARNING, Messages.get("common.tip"),
                    Messages.get("host.validate.selectHost"));
            return;
        }
        new HostForm(isEdit, selectedHost, title).show();
    }

    /**
     * 复制为新服务器：以选中服务器为模板新增，保留隐藏字段与已保存凭证
     */
    void popupCopyPan(HostServerConfig copyFrom, String title) {
        if (title == null || title.isBlank()) {
            EasyHostSettingMenu.showAlert(parentStage, Alert.AlertType.WARNING, Messages.get("common.tip"),
                    Messages.get("host.validate.noGroup"));
            return;
        }
        HostForm form = new HostForm(false, null, title);
        form.copyFrom = copyFrom;
        form.show();
    }

    void openSshSettings(HostServerConfig host, boolean jump) {
        HostForm form = new HostForm(true, host, host.getEnv());
        form.show();
        form.focusSshSettings(jump);
    }

    private final class HostForm {
        private final boolean isEdit;
        private final HostServerConfig selectedHost;
        private final String environment;
        private final Stage dialog = new Stage();
        private final Map<Control, Label> errorLabels = new HashMap<>();

        private final TextField nameField = new TextField();
        private final TextField ipField = new TextField();
        private final TextField portField = new TextField("22");
        private final TextField usernameField = new TextField();
        private final PasswordField passwordField = new PasswordField();
        private final TextField keyPathField = new TextField();
        private final PasswordField passphraseField = new PasswordField();
        private final TextField baseDirField = new TextField();
        private final TextField backupDirField = new TextField();
        private final TextField jumpHostField = new TextField();
        private final TextField jumpPortField = new TextField("22");
        private final TextField jumpUsernameField = new TextField();
        private final PasswordField jumpPasswordField = new PasswordField();
        private final TextField jumpKeyPathField = new TextField();
        private final PasswordField jumpPassphraseField = new PasswordField();
        private final TextField relayUrlField = new TextField();
        private final TextField agentIdField = new TextField();
        private final PasswordField agentTokenField = new PasswordField();
        private final TextField hookTimeoutField = new TextField(String.valueOf(EasyHostHookConfig.DEFAULT_TIMEOUT_SECONDS));
        private final TextArea preHookField = new TextArea();
        private final TextArea postHookField = new TextArea();

        private final RadioButton passwordAuthRadio = new RadioButton(Messages.get("host.form.authPassword"));
        private final RadioButton keyAuthRadio = new RadioButton(Messages.get("host.form.authKey"));
        private final RadioButton sftpChannelRadio = new RadioButton(Messages.get("host.form.channelSftp"));
        private final RadioButton agentChannelRadio = new RadioButton(Messages.get("host.form.channelAgent"));
        private final RadioButton jumpPasswordAuthRadio = new RadioButton(Messages.get("host.form.authPassword"));
        private final RadioButton jumpKeyAuthRadio = new RadioButton(Messages.get("host.form.authKey"));
        private final CheckBox jumpEnableCheck = new CheckBox(Messages.get("host.form.jumpEnable"));
        private final CheckBox incrementalSyncCheck = new CheckBox(Messages.get("host.form.incrementalSyncHint"));

        private final Label formErrorLabel = new Label();
        private final Label testStatusLabel = new Label(Messages.get("host.test.notTested"));
        private final Button testButton = new Button(Messages.get("host.testConnection"));
        private final Button saveButton = new Button();
        private final Button cancelButton = new Button(Messages.get("common.cancel"));
        private final TabPane tabPane = new TabPane();
        private final ComboBox<String> targetPolicy = policyBox();
        private final ComboBox<String> jumpPolicy = policyBox();
        private final TitledPane sshSettings = new TitledPane();
        private final VBox jumpContent = new VBox(6);
        private final VBox testHelp = new VBox();
        private Tab connectionTab;
        private Tab deploymentTab;
        private final GridPane authGrid = new GridPane();
        private final GridPane jumpGrid = new GridPane();
        private final GridPane jumpAuthGrid = new GridPane();
        private final GridPane agentGrid = new GridPane();

        private boolean dirty;
        private boolean initializing = true;
        private boolean autoBaseDir = true;
        private boolean autoBackupDir = true;
        private boolean updatingDirectories;
        private int testGeneration;
        private boolean testing;
        private HostConnectionTester.Handle testHandle;
        /** “复制为新”模板：保留隐藏字段与已保存凭证 */
        private HostServerConfig copyFrom;

        /** 凭证来源（编辑为选中主机，复制为模板主机） */
        private HostServerConfig secretSource() {
            return copyFrom != null ? copyFrom : selectedHost;
        }

        private HostForm(boolean isEdit, HostServerConfig selectedHost, String environment) {
            this.isEdit = isEdit;
            this.selectedHost = selectedHost;
            this.environment = environment;
        }

        private void show() {
            dialog.setTitle(Messages.get(isEdit ? "host.edit.title" : "host.add.title", environment));
            dialog.initModality(Modality.WINDOW_MODAL);
            dialog.initOwner(parentStage);
            dialog.initStyle(javafx.stage.StageStyle.UNDECORATED);
            dialog.setMinWidth(680);
            dialog.setMinHeight(560);

            configureControls();
            connectionTab = new Tab(Messages.get("host.form.connectionTab"), scroll(createConnectionPage()));
            deploymentTab = new Tab(Messages.get("host.form.deploymentTab"), scroll(createDeploymentPage()));
            connectionTab.setClosable(false);
            deploymentTab.setClosable(false);
            tabPane.getTabs().setAll(connectionTab, deploymentTab);

            populate();
            configureValidationAndDirtyTracking();
            toggleChannelRows();

            formErrorLabel.setWrapText(true);
            formErrorLabel.getStyleClass().add("text-error");
            testStatusLabel.setWrapText(true);
            testStatusLabel.setMaxWidth(Double.MAX_VALUE);
            testHelp.managedProperty().bind(Bindings.isNotEmpty(testHelp.getChildren()));
            saveButton.setText(Messages.get(isEdit ? "host.save.changes" : "host.save.server"));
            saveButton.getStyleClass().add(EasyTheme.BTN_PRIMARY);
            cancelButton.getStyleClass().add(EasyTheme.BTN_SECONDARY);
            testButton.getStyleClass().add(EasyTheme.BTN_SECONDARY);
            saveButton.setDefaultButton(true);
            saveButton.setOnAction(event -> save());
            cancelButton.setCancelButton(true);
            cancelButton.setOnAction(event -> requestClose(null));
            testButton.setOnAction(event -> {
                if (testing) {
                    cancelTest();
                } else {
                    testConnection();
                }
            });

            HBox actions = new HBox(10, testButton, new javafx.scene.layout.Region(), cancelButton, saveButton);
            HBox.setHgrow(actions.getChildren().get(1), Priority.ALWAYS);
            actions.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
            actions.getStyleClass().add("form-actions");
            Label keyHint = new Label(Messages.get("host.form.keyHint"));
            keyHint.getStyleClass().add("field-hint");
            Label titleLabel = new Label(Messages.get(isEdit ? "host.edit.title" : "host.add.title", environment));
            titleLabel.getStyleClass().add("section-header");
            Label unsavedLabel = new Label(Messages.get("host.form.unsaved"));
            unsavedLabel.getStyleClass().add("field-hint");
            Button closeButton = new Button();
            closeButton.setGraphic(com.easy.deploy.ui.component.common.EasyIcons.close());
            closeButton.getStyleClass().add("window-button");
            closeButton.setOnAction(event -> requestClose(null));
            javafx.scene.layout.Region headerSpacer = new javafx.scene.layout.Region();
            HBox.setHgrow(headerSpacer, Priority.ALWAYS);
            HBox header = new HBox(10, titleLabel, headerSpacer, unsavedLabel, closeButton);
            header.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
            header.getStyleClass().add("dialog-header");
            BorderPane root = new BorderPane();
            root.getStyleClass().add("dialog-root");
            root.setTop(header);
            root.setCenter(tabPane);
            VBox bottom = new VBox(4, formErrorLabel, testStatusLabel, testHelp, actions, keyHint);
            VBox.setMargin(formErrorLabel, new Insets(8, 24, 0, 24));
            VBox.setMargin(testStatusLabel, new Insets(0, 24, 4, 24));
            VBox.setMargin(testHelp, new Insets(0, 24, 4, 24));
            VBox.setMargin(keyHint, new Insets(0, 24, 8, 24));
            root.setBottom(bottom);

            com.easy.deploy.ui.component.common.WindowChrome.install(dialog, root, header, 720, 680);
            dialog.setOnCloseRequest(this::requestClose);
            dialog.show();
            initializing = false;
            updateDefaultDirectories();
            Platform.runLater(nameField::requestFocus);
        }

        private void configureControls() {
            portField.setTextFormatter(integerFormatter(22));
            jumpPortField.setTextFormatter(integerFormatter(22));
            hookTimeoutField.setTextFormatter(integerFormatter(EasyHostHookConfig.DEFAULT_TIMEOUT_SECONDS));
            keyPathField.setMinWidth(300);
            relayUrlField.setPromptText("http://relay-host:8765");
            preHookField.setPromptText(Messages.get("host.form.preHookPrompt"));
            postHookField.setPromptText(Messages.get("host.form.postHookPrompt"));
            preHookField.setPrefRowCount(3);
            postHookField.setPrefRowCount(3);
            incrementalSyncCheck.setSelected(true);

            for (RadioButton option : new RadioButton[]{sftpChannelRadio, agentChannelRadio,
                    passwordAuthRadio, keyAuthRadio, jumpPasswordAuthRadio, jumpKeyAuthRadio}) {
                option.getStyleClass().add("segmented-radio");
            }

            ToggleGroup authGroup = new ToggleGroup();
            passwordAuthRadio.setToggleGroup(authGroup);
            keyAuthRadio.setToggleGroup(authGroup);
            passwordAuthRadio.setSelected(true);
            ToggleGroup channelGroup = new ToggleGroup();
            sftpChannelRadio.setToggleGroup(channelGroup);
            agentChannelRadio.setToggleGroup(channelGroup);
            sftpChannelRadio.setSelected(true);
            ToggleGroup jumpAuthGroup = new ToggleGroup();
            jumpPasswordAuthRadio.setToggleGroup(jumpAuthGroup);
            jumpKeyAuthRadio.setToggleGroup(jumpAuthGroup);
            jumpPasswordAuthRadio.setSelected(true);

            passwordAuthRadio.setOnAction(event -> toggleChannelRows());
            keyAuthRadio.setOnAction(event -> toggleChannelRows());
            sftpChannelRadio.setOnAction(event -> toggleChannelRows());
            agentChannelRadio.setOnAction(event -> toggleChannelRows());
            jumpEnableCheck.setOnAction(event -> toggleChannelRows());
            jumpPasswordAuthRadio.setOnAction(event -> toggleChannelRows());
            jumpKeyAuthRadio.setOnAction(event -> toggleChannelRows());
        }

        private ScrollPane scroll(Node content) {
            ScrollPane scrollPane = new ScrollPane(content);
            scrollPane.setFitToWidth(true);
            scrollPane.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
            return scrollPane;
        }

        private VBox createConnectionPage() {
            Label basicTitle = new Label(Messages.get("host.form.basicInfo"));
            basicTitle.getStyleClass().add("form-section");
            Label basicHint = new Label(Messages.get("host.form.nameHint"));
            basicHint.getStyleClass().add("field-hint");
            javafx.scene.layout.Region basicSpacer = new javafx.scene.layout.Region();
            HBox.setHgrow(basicSpacer, Priority.ALWAYS);
            HBox basicHeader = new HBox(10, basicTitle, basicSpacer, basicHint);
            basicHeader.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
            GridPane basic = grid();
            int row = 0;
            row = addRow(basic, row, Messages.get("host.form.name"), nameField, false);
            ipField.setMaxWidth(Double.MAX_VALUE);
            portField.setPrefWidth(72);
            HBox addressBox = new HBox(8, ipField, new Label(":"), portField);
            addressBox.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
            HBox.setHgrow(ipField, Priority.ALWAYS);
            row = addRow(basic, row, Messages.get("host.form.ip"), addressBox, ipField, true);
            errorLabels.put(portField, errorLabels.get(ipField));
            addRow(basic, row, Messages.get("host.form.username"), usernameField, true);

            GridPane channelGrid = grid();
            Label channelTitle = new Label(Messages.get("host.form.channelType"));
            channelTitle.getStyleClass().add("form-section");
            channelGrid.add(channelTitle, 0, 0);
            channelGrid.add(new HBox(8, sftpChannelRadio, agentChannelRadio), 1, 0);
            Label channelHint = new Label(Messages.get("host.form.channelHint"));
            channelHint.getStyleClass().add("field-hint");
            channelGrid.add(channelHint, 1, 1);
            addRow(channelGrid, 2, Messages.get("host.form.authType"),
                    new HBox(8, passwordAuthRadio, keyAuthRadio), false);

            int authRow = 0;
            authRow = addRow(authGrid, authRow, Messages.get("host.form.password"), passwordField, true);
            Label secretHint = new Label(Messages.get("host.form.secretStorageHint"));
            secretHint.getStyleClass().add("field-hint");
            authGrid.add(secretHint, 1, authRow);
            authRow += 2;
            HBox keyPathBox = new HBox(8, keyPathField, browseButton(keyPathField));
            HBox.setHgrow(keyPathField, Priority.ALWAYS);
            authRow = addRow(authGrid, authRow, Messages.get("host.form.keyPath"), keyPathBox, keyPathField, true);
            addRow(authGrid, authRow, Messages.get("host.form.passphrase"), passphraseField, false);
            configureGrid(authGrid);

            int jumpRow = 0;
            jumpRow = addRow(jumpGrid, jumpRow, Messages.get("host.form.jumpHost"), jumpHostField, true);
            jumpRow = addRow(jumpGrid, jumpRow, Messages.get("host.form.jumpPort"), jumpPortField, true);
            jumpRow = addRow(jumpGrid, jumpRow, Messages.get("host.form.jumpUsername"), jumpUsernameField, true);
            addRow(jumpGrid, jumpRow, Messages.get("host.form.authType"),
                    new HBox(15, jumpPasswordAuthRadio, jumpKeyAuthRadio), false);
            int jumpAuthRow = 0;
            jumpAuthRow = addRow(jumpAuthGrid, jumpAuthRow, Messages.get("host.form.password"), jumpPasswordField, true);
            HBox jumpKeyBox = new HBox(8, jumpKeyPathField, browseButton(jumpKeyPathField));
            HBox.setHgrow(jumpKeyPathField, Priority.ALWAYS);
            jumpAuthRow = addRow(jumpAuthGrid, jumpAuthRow, Messages.get("host.form.keyPath"), jumpKeyBox, jumpKeyPathField, true);
            addRow(jumpAuthGrid, jumpAuthRow, Messages.get("host.form.passphrase"), jumpPassphraseField, false);
            configureGrid(jumpGrid);
            configureGrid(jumpAuthGrid);
            Label jumpHint = new Label(Messages.get("host.form.jumpHint"));
            jumpHint.getStyleClass().add("field-hint");
            jumpHint.setWrapText(true);
            jumpContent.getChildren().addAll(jumpEnableCheck, jumpHint, jumpGrid, jumpAuthGrid);
            jumpContent.getStyleClass().addAll("status-box", "neutral");

            int agentRow = 0;
            agentRow = addRow(agentGrid, agentRow, Messages.get("host.form.agentRelayUrl"), relayUrlField, true);
            agentRow = addRow(agentGrid, agentRow, Messages.get("host.form.agentId"), agentIdField, true);
            addRow(agentGrid, agentRow, Messages.get("host.form.agentToken"), agentTokenField, true);
            configureGrid(agentGrid);

            VBox page = new VBox(14, basicHeader, basic, channelGrid,
                    authGrid, jumpContent, sshSettingsPane(), agentGrid);
            page.setPadding(new Insets(24, 8, 24, 8));
            return page;
        }

        private ComboBox<String> policyBox() {
            ComboBox<String> policy = new ComboBox<>();
            policy.getItems().setAll(Messages.get("host.ssh.standard"), Messages.get("host.ssh.legacy"));
            policy.getSelectionModel().selectFirst();
            policy.setMaxWidth(Double.MAX_VALUE);
            return policy;
        }

        private TitledPane sshSettingsPane() {
            GridPane policies = grid();
            Label targetLabel = new Label(Messages.get("host.ssh.target"));
            targetLabel.setLabelFor(targetPolicy);
            Label jumpLabel = new Label(Messages.get("host.ssh.jump"));
            jumpLabel.setLabelFor(jumpPolicy);
            policies.addRow(0, targetLabel, targetPolicy);
            policies.addRow(1, jumpLabel, jumpPolicy);
            for (Control control : new Control[]{jumpLabel, jumpPolicy}) {
                control.visibleProperty().bind(jumpEnableCheck.selectedProperty());
                control.managedProperty().bind(control.visibleProperty());
            }
            Label warning = new Label(Messages.get("host.ssh.warning"));
            warning.getStyleClass().addAll("status-box", "warning");
            warning.setWrapText(true);
            warning.setMaxWidth(Double.MAX_VALUE);
            sshSettings.setText(Messages.get("host.ssh.advanced"));
            sshSettings.getStyleClass().add("ssh-settings");
            sshSettings.setContent(new VBox(8, policies, warning));
            sshSettings.setAnimated(false);
            sshSettings.setExpanded(false);
            sshSettings.expandedProperty().addListener((obs, wasExpanded, expanded) -> {
                if (expanded && !initializing) {
                    Platform.runLater(this::scrollToSshSettings);
                }
            });
            return sshSettings;
        }

        private void focusSshSettings(boolean jump) {
            tabPane.getSelectionModel().select(connectionTab);
            sshSettings.setExpanded(true);
            Platform.runLater(() -> {
                (jump ? jumpPolicy : targetPolicy).requestFocus();
                scrollToSshSettings();
            });
        }

        private void scrollToSshSettings() {
            // An expanded pane changes the scroll range on the next layout pass.
            dialog.getScene().getRoot().applyCss();
            dialog.getScene().getRoot().layout();
            ScrollPane scroll = (ScrollPane) connectionTab.getContent();
            scroll.setVvalue(scroll.getVmax());
        }

        private VBox createDeploymentPage() {
            GridPane paths = grid();
            int row = 0;
            row = addRow(paths, row, Messages.get("host.form.baseDir"), baseDirField, true);
            row = addRow(paths, row, Messages.get("host.form.backupDir"), backupDirField, true);
            addRow(paths, row, Messages.get("host.form.incrementalSync"), incrementalSyncCheck, false);

            GridPane hooks = grid();
            int hookRow = 0;
            hookRow = addRow(hooks, hookRow, Messages.get("host.form.preHook"), preHookField, false);
            hookRow = addRow(hooks, hookRow, Messages.get("host.form.postHook"), postHookField, false);
            addRow(hooks, hookRow, Messages.get("host.form.hookTimeout"), hookTimeoutField, true);
            Label preHint = new Label(Messages.get("host.form.preHookHint"));
            Label postHint = new Label(Messages.get("host.form.postHookHint"));
            preHint.setWrapText(true);
            postHint.setWrapText(true);
            javafx.scene.control.TitledPane advanced = new javafx.scene.control.TitledPane(
                    Messages.get("host.form.advancedDeploy"), new VBox(8, preHint, hooks, postHint));
            advanced.setExpanded(isEdit && (selectedHost != null && hookConfigStore.loadHookConfig(selectedHost.getId()) != null));
            VBox page = new VBox(16, paths, advanced);
            page.setPadding(new Insets(24, 8, 24, 8));
            return page;
        }

        private GridPane grid() {
            GridPane grid = new GridPane();
            grid.setHgap(8);
            grid.setVgap(5);
            configureGrid(grid);
            return grid;
        }

        private void configureGrid(GridPane grid) {
            grid.setHgap(8);
            grid.setVgap(5);
            if (grid.getColumnConstraints().isEmpty()) {
                ColumnConstraints labels = new ColumnConstraints(110);
                ColumnConstraints fields = new ColumnConstraints();
                fields.setHgrow(Priority.ALWAYS);
                fields.setFillWidth(true);
                grid.getColumnConstraints().addAll(labels, fields);
            }
        }

        private int addRow(GridPane grid, int row, String labelText, Node field, boolean required) {
            return addRow(grid, row, labelText, field, field instanceof Control control ? control : null, required);
        }

        private int addRow(GridPane grid, int row, String labelText, Node field, Control errorControl, boolean required) {
            Label label = new Label(labelText + (required ? " *" : ""));
            label.setLabelFor(field);
            grid.add(label, 0, row);
            grid.add(field, 1, row);
            GridPane.setHgrow(field, Priority.ALWAYS);
            if (errorControl != null) {
                Label error = new Label();
                error.setWrapText(true);
                error.getStyleClass().add("text-error");
                error.setManaged(false);
                error.setVisible(false);
                grid.add(error, 1, row + 1);
                errorLabels.put(errorControl, error);
            }
            return row + 2;
        }

        private Button browseButton(TextField target) {
            Button button = new Button(Messages.get("host.form.keyPathBrowse"));
            button.setOnAction(event -> {
                FileChooser chooser = new FileChooser();
                String current = trim(target.getText());
                File startDir = !current.isEmpty() ? new File(current).getParentFile() : null;
                if (startDir == null || !startDir.isDirectory()) {
                    startDir = new File(System.getProperty("user.home", "."));
                }
                chooser.setInitialDirectory(startDir);
                File chosen = chooser.showOpenDialog(dialog);
                if (chosen != null) {
                    target.setText(chosen.getAbsolutePath());
                }
            });
            return button;
        }

        private void populate() {
            updatingDirectories = true;
            HostServerConfig source = isEdit ? selectedHost : copyFrom;
            if (source != null) {
                nameField.setText(source.getDisplayName());
                ipField.setText(source.getIp());
                portField.setText(source.getPort());
                usernameField.setText(source.getUsername());
                keyPathField.setText(nullToEmpty(source.getPrivateKeyPath()));
                baseDirField.setText(source.getBaseDir());
                backupDirField.setText(source.getBackupDir());
                keyAuthRadio.setSelected(source.isKeyAuth());
                passwordAuthRadio.setSelected(!source.isKeyAuth());
                agentChannelRadio.setSelected(source.isAgentChannel());
                sftpChannelRadio.setSelected(!source.isAgentChannel());
                jumpEnableCheck.setSelected(source.hasJumpConfig());
                // A copied server must explicitly opt in again for its new endpoint.
                if (isEdit) {
                    targetPolicy.getSelectionModel().select(source.isAllowLegacyRsaHostKey() ? 1 : 0);
                    jumpPolicy.getSelectionModel().select(source.isJumpAllowLegacyRsaHostKey() ? 1 : 0);
                    sshSettings.setExpanded(source.isAllowLegacyRsaHostKey()
                            || (source.hasJumpConfig() && source.isJumpAllowLegacyRsaHostKey()));
                }
                jumpHostField.setText(nullToEmpty(source.getJumpHost()));
                jumpPortField.setText(source.getJumpPort() == null || source.getJumpPort().isBlank()
                        ? "22" : source.getJumpPort());
                jumpUsernameField.setText(nullToEmpty(source.getJumpUsername()));
                jumpKeyAuthRadio.setSelected(source.isJumpKeyAuth());
                jumpPasswordAuthRadio.setSelected(!source.isJumpKeyAuth());
                jumpKeyPathField.setText(nullToEmpty(source.getJumpPrivateKeyPath()));
                relayUrlField.setText(nullToEmpty(source.getAgentRelayUrl()));
                agentIdField.setText(nullToEmpty(source.getAgentId()));
                EasyHostHookConfig hook = hookConfigStore.loadHookConfig(source.getId());
                if (hook != null) {
                    incrementalSyncCheck.setSelected(hook.isIncrementalSyncEnabled());
                    preHookField.setText(nullToEmpty(hook.getPreHook()));
                    postHookField.setText(nullToEmpty(hook.getPostHook()));
                    hookTimeoutField.setText(String.valueOf(hook.getHookTimeoutSeconds()));
                }
                autoBaseDir = false;
                autoBackupDir = false;
                setSecretHint(passwordField, source.getPassword());
                setSecretHint(passphraseField, source.getPassphrase());
                setSecretHint(jumpPasswordField, source.getJumpPassword());
                setSecretHint(jumpPassphraseField, source.getJumpPassphrase());
                setSecretHint(agentTokenField, source.getAgentToken());
                if (!isEdit) {
                    nameField.setText(source.getDisplayName() == null || source.getDisplayName().isBlank()
                            ? "" : source.getDisplayName() + Messages.get("host.copy.nameSuffix"));
                }
            }
            updatingDirectories = false;
            updateDefaultDirectories();
        }

        private void setSecretHint(PasswordField field, String storedValue) {
            if (storedValue != null && !storedValue.isEmpty()) {
                field.setPromptText(Messages.get("host.form.savedSecret"));
            }
        }

        private void configureValidationAndDirtyTracking() {
            targetPolicy.valueProperty().addListener((obs, oldValue, newValue) -> markDirty(targetPolicy));
            jumpPolicy.valueProperty().addListener((obs, oldValue, newValue) -> markDirty(jumpPolicy));
            addBlurValidation(ipField);
            addBlurValidation(portField);
            addBlurValidation(usernameField);
            addBlurValidation(passwordField);
            addBlurValidation(keyPathField);
            addBlurValidation(baseDirField);
            addBlurValidation(backupDirField);
            addBlurValidation(jumpHostField);
            addBlurValidation(jumpPortField);
            addBlurValidation(jumpUsernameField);
            addBlurValidation(jumpPasswordField);
            addBlurValidation(jumpKeyPathField);
            addBlurValidation(relayUrlField);
            addBlurValidation(agentIdField);
            addBlurValidation(agentTokenField);
            addBlurValidation(hookTimeoutField);

            for (Control control : new Control[]{nameField, ipField, portField, usernameField, passwordField,
                    keyPathField, passphraseField, baseDirField, backupDirField, jumpHostField, jumpPortField,
                    jumpUsernameField, jumpPasswordField, jumpKeyPathField, jumpPassphraseField, relayUrlField,
                    agentIdField, agentTokenField, hookTimeoutField, preHookField, postHookField}) {
                if (control instanceof TextField textField) {
                    textField.textProperty().addListener((obs, oldValue, newValue) -> markDirty(control));
                } else if (control instanceof TextArea textArea) {
                    textArea.textProperty().addListener((obs, oldValue, newValue) -> markDirty(control));
                }
            }
            for (RadioButton radio : new RadioButton[]{passwordAuthRadio, keyAuthRadio, sftpChannelRadio,
                    agentChannelRadio, jumpPasswordAuthRadio, jumpKeyAuthRadio}) {
                radio.selectedProperty().addListener((obs, oldValue, newValue) -> markDirty(radio));
            }
            jumpEnableCheck.selectedProperty().addListener((obs, oldValue, newValue) -> markDirty(jumpEnableCheck));
            incrementalSyncCheck.selectedProperty().addListener((obs, oldValue, newValue) -> markDirty(incrementalSyncCheck));

            usernameField.textProperty().addListener((obs, oldValue, newValue) -> updateDefaultDirectories());
            baseDirField.textProperty().addListener((obs, oldValue, newValue) -> {
                if (!updatingDirectories) {
                    autoBaseDir = false;
                }
            });
            backupDirField.textProperty().addListener((obs, oldValue, newValue) -> {
                if (!updatingDirectories) {
                    autoBackupDir = false;
                }
            });
        }

        private void addBlurValidation(Control control) {
            control.focusedProperty().addListener((obs, wasFocused, focused) -> {
                if (!focused && !initializing) {
                    validateControl(control);
                }
            });
        }

        private void markDirty(Control control) {
            if (initializing) {
                return;
            }
            if (control == ipField || control == portField) {
                targetPolicy.getSelectionModel().selectFirst();
            } else if (control == jumpHostField || control == jumpPortField) {
                jumpPolicy.getSelectionModel().selectFirst();
            }
            dirty = true;
            clearError(control);
            if (isConnectionControl(control)) {
                invalidateConnectionTest();
            }
        }

        private boolean isConnectionControl(Control control) {
            return control != baseDirField && control != backupDirField && control != incrementalSyncCheck
                    && control != preHookField && control != postHookField && control != hookTimeoutField;
        }

        private void updateDefaultDirectories() {
            if (isEdit || initializing) {
                return;
            }
            String username = trim(usernameField.getText());
            if (username.isEmpty()) {
                return;
            }
            updatingDirectories = true;
            try {
                if (autoBaseDir) {
                    baseDirField.setText(defaultBaseDir(username));
                }
                if (autoBackupDir) {
                    backupDirField.setText(defaultBackupDir(username));
                }
            } finally {
                updatingDirectories = false;
            }
        }

        private void toggleChannelRows() {
            boolean agent = agentChannelRadio.isSelected();
            boolean keyAuth = keyAuthRadio.isSelected();
            setVisible(agentGrid, agent);
            setVisible(authGrid, !agent);
            setVisible(jumpContent, !agent);
            setVisible(sshSettings, !agent);
            setVisible(jumpGrid, !agent && jumpEnableCheck.isSelected());
            setVisible(jumpAuthGrid, !agent && jumpEnableCheck.isSelected());
            setGridRowVisible(authGrid, passwordField, !keyAuth);
            setGridRowVisible(authGrid, keyPathField, keyAuth);
            setGridRowVisible(authGrid, passphraseField, keyAuth);
            boolean jumpKey = jumpKeyAuthRadio.isSelected();
            setGridRowVisible(jumpAuthGrid, jumpPasswordField, !jumpKey);
            setGridRowVisible(jumpAuthGrid, jumpKeyPathField, jumpKey);
            setGridRowVisible(jumpAuthGrid, jumpPassphraseField, jumpKey);
        }

        private void setGridRowVisible(GridPane grid, Control field, boolean visible) {
            Node rowNode = field;
            while (rowNode.getParent() != null && rowNode.getParent() != grid) {
                rowNode = rowNode.getParent();
            }
            Integer row = GridPane.getRowIndex(rowNode);
            if (row == null) {
                return;
            }
            for (Node node : grid.getChildren()) {
                Integer nodeRow = GridPane.getRowIndex(node);
                if (nodeRow != null && (nodeRow == row || nodeRow == row + 1)) {
                    setVisible(node, visible);
                }
            }
        }

        private void setVisible(Node node, boolean visible) {
            node.setVisible(visible);
            node.setManaged(visible);
        }

        private void invalidateConnectionTest() {
            if (initializing) {
                return;
            }
            testHelp.getChildren().clear();
            testGeneration++;
            if (testing) {
                cancelTest();
            }
            testing = false;
            testButton.setDisable(false);
            saveButton.setDisable(false);
            testStatusLabel.setText(Messages.get("host.test.configurationChanged"));
            setStatusClass(testStatusLabel, "text-secondary");
        }

        private void testConnection() {
            HostServerConfig probe = buildConfig();
            String error = validateConnection(probe);
            if (error != null) {
                showFormError(error, ipField, 0);
                return;
            }
            testHelp.getChildren().clear();
            int generation = ++testGeneration;
            testing = true;
            testButton.setText(Messages.get("common.cancel"));
            saveButton.setDisable(true);
            testStatusLabel.setText(Messages.get("host.test.testingChannel", probe.isAgentChannel() ? "Agent" : "SFTP"));
            setStatusClass(testStatusLabel, "text-secondary");
            testHandle = HostConnectionTester.test(probe, result -> {
                if (generation != testGeneration) {
                    return;
                }
                testing = false;
                testHandle = null;
                testButton.setText(Messages.get("host.testConnection"));
                saveButton.setDisable(false);
                if (result == null) {
                    testStatusLabel.setText(Messages.get("host.test.successAt", LocalTime.now().withNano(0)
                            .format(DateTimeFormatter.ISO_LOCAL_TIME)));
                    setStatusClass(testStatusLabel, "text-success");
                } else {
                    testStatusLabel.setText(Messages.get("host.test.failedInline", result.message()));
                    if (result.hostKeyError() != null) {
                        testHelp.getChildren().setAll(HostKeyHelp.actions(dialog, result.hostKeyError(),
                                () -> focusSshSettings(result.hostKeyError().isJumpHost())));
                    }
                    setStatusClass(testStatusLabel, "text-error");
                }
            });
        }

        /**
         * 取消进行中的测试：取消底层任务并关闭已建立的会话，状态回到未测试
         */
        private void cancelTest() {
            if (testHandle != null) {
                testHandle.cancel();
                testHandle = null;
            }
            testing = false;
            testButton.setText(Messages.get("host.testConnection"));
            saveButton.setDisable(false);
            testStatusLabel.setText(Messages.get("host.test.notTested"));
            setStatusClass(testStatusLabel, "text-secondary");
        }

        private void save() {
            HostServerConfig config = buildConfig();
            java.util.List<String> errors = validateAll(config);
            if (!errors.isEmpty()) {
                // 全量校验：标记所有错误字段、页签显示错误数量、聚焦首个错误
                showFormErrors(config, errors);
                return;
            }
            clearTabErrorBadges();
            saveButton.setDisable(true);
            saveButton.setText(Messages.get("host.save.saving"));
            try {
                // 主机与钩子在同一事务中提交：任一步失败整体回滚，表单保留且不显示整体成功
                EasyHostHookConfig hookConfig = buildHookConfig();
                if (isEdit) {
                    config.setId(selectedHost.getId());
                }
                int hostId = multiEnvManager.saveHostWithHook(config, hookConfig);
                dirty = false;
                dialog.close();
                savedCallback.accept(hostId);
            } catch (Exception e) {
                saveButton.setDisable(false);
                saveButton.setText(Messages.get(isEdit ? "host.save.changes" : "host.save.server"));
                showFormError(Messages.get("host.save.failedInline", HostConnectionTester.rootMessage(e)), null, 0);
            }
        }

        /**
         * 全量校验：在相关页签上标记所有错误字段，页签标题显示错误数量，
         * 底部显示首个错误并聚焦对应字段。
         */
        private void showFormErrors(HostServerConfig config, java.util.List<String> errors) {
            int connectionErrors = 0;
            int deploymentErrors = 0;
            Control firstTarget = null;
            int firstTabIndex = 0;
            for (String error : errors) {
                Control target = errorControl(config, error);
                int tabIndex = tabIndexOf(target);
                if (tabIndex == 0) {
                    connectionErrors++;
                } else {
                    deploymentErrors++;
                }
                setError(target, error);
                if (firstTarget == null) {
                    firstTarget = target;
                    firstTabIndex = tabIndex;
                }
            }
            updateTabBadges(connectionErrors, deploymentErrors);
            formErrorLabel.setText(errors.get(0));
            tabPane.getSelectionModel().select(firstTabIndex);
            if (firstTarget != null) {
                firstTarget.requestFocus();
                if (firstTarget instanceof TextField textField) {
                    textField.selectAll();
                }
            }
        }

        /** 页签错误数量徽标：连接页与部署页 */
        private void updateTabBadges(int connectionErrors, int deploymentErrors) {
            connectionTab.setText(Messages.get("host.form.connectionTab")
                    + (connectionErrors > 0 ? " (" + connectionErrors + ")" : ""));
            deploymentTab.setText(Messages.get("host.form.deploymentTab")
                    + (deploymentErrors > 0 ? " (" + deploymentErrors + ")" : ""));
        }

        private void clearTabErrorBadges() {
            connectionTab.setText(Messages.get("host.form.connectionTab"));
            deploymentTab.setText(Messages.get("host.form.deploymentTab"));
        }

        private int tabIndexOf(Control target) {
            return target == baseDirField || target == backupDirField
                    || target == hookTimeoutField || target == preHookField || target == postHookField ? 1 : 0;
        }

        private EasyHostHookConfig buildHookConfig() {
            EasyHostHookConfig hookConfig = new EasyHostHookConfig();
            String preHook = trim(preHookField.getText());
            String postHook = trim(postHookField.getText());
            hookConfig.setPreHook(preHook.isEmpty() ? null : preHook);
            hookConfig.setPostHook(postHook.isEmpty() ? null : postHook);
            int timeout = EasyHostHookConfig.DEFAULT_TIMEOUT_SECONDS;
            String timeoutText = trim(hookTimeoutField.getText());
            if (!timeoutText.isEmpty()) {
                timeout = Integer.parseInt(timeoutText);
            }
            hookConfig.setHookTimeoutSeconds(timeout);
            hookConfig.setIncrementalSyncEnabled(incrementalSyncCheck.isSelected());
            return hookConfig;
        }

        private HostServerConfig buildConfig() {
            HostServerConfig config = new HostServerConfig();
            boolean agent = agentChannelRadio.isSelected();
            boolean keyAuth = keyAuthRadio.isSelected();
            boolean jump = !agent && jumpEnableCheck.isSelected();
            boolean jumpKey = jumpKeyAuthRadio.isSelected();
            config.setEnv(environment);
            config.setDisplayName(trim(nameField.getText()));
            config.setIp(trim(ipField.getText()));
            config.setPort(trim(portField.getText()));
            config.setUsername(trim(usernameField.getText()));
            config.setBaseDir(trim(baseDirField.getText()));
            config.setBackupDir(trim(backupDirField.getText()));
            config.setAuthType(keyAuth ? HostServerConfig.AUTH_TYPE_KEY : HostServerConfig.AUTH_TYPE_PASSWORD);
            config.setPrivateKeyPath(trim(keyPathField.getText()));
            config.setChannelType(agent ? HostServerConfig.CHANNEL_TYPE_AGENT : HostServerConfig.CHANNEL_TYPE_SFTP);
            config.setAllowLegacyRsaHostKey(!agent && targetPolicy.getSelectionModel().getSelectedIndex() == 1);
            config.setJumpAllowLegacyRsaHostKey(jump && jumpPolicy.getSelectionModel().getSelectedIndex() == 1);
            if (isEdit || copyFrom != null) {
                HostServerConfig source = secretSource();
                config.setPassword(keyAuth ? null : secretForSave(passwordField, source.getPassword()));
                config.setPassphrase(keyAuth ? secretForSave(passphraseField, source.getPassphrase()) : null);
                config.setJumpPassword(jump && !jumpKey ? secretForSave(jumpPasswordField, source.getJumpPassword()) : null);
                config.setJumpPassphrase(jump && jumpKey ? secretForSave(jumpPassphraseField, source.getJumpPassphrase()) : null);
                config.setAgentToken(agent ? secretForSave(agentTokenField, source.getAgentToken()) : null);
            } else {
                config.setPassword(keyAuth ? null : encryptIfPresent(passwordField.getText()));
                config.setPassphrase(keyAuth ? encryptIfPresent(passphraseField.getText()) : null);
                config.setJumpPassword(jump && !jumpKey ? encryptIfPresent(jumpPasswordField.getText()) : null);
                config.setJumpPassphrase(jump && jumpKey ? encryptIfPresent(jumpPassphraseField.getText()) : null);
                config.setAgentToken(agent ? encryptIfPresent(agentTokenField.getText()) : null);
            }
            if (jump) {
                config.setJumpHost(trim(jumpHostField.getText()));
                config.setJumpPort(trim(jumpPortField.getText()));
                config.setJumpUsername(trim(jumpUsernameField.getText()));
                config.setJumpAuthType(jumpKey ? HostServerConfig.AUTH_TYPE_KEY : HostServerConfig.AUTH_TYPE_PASSWORD);
                config.setJumpPrivateKeyPath(trim(jumpKeyPathField.getText()));
            }
            if (agent) {
                config.setAgentRelayUrl(trim(relayUrlField.getText()));
                config.setAgentId(trim(agentIdField.getText()));
            }
            return config;
        }

        private String secretForSave(PasswordField field, String storedValue) {
            return field.getText().isEmpty() ? storedValue : RSAUtils.encrypt(field.getText());
        }

        private String encryptIfPresent(String value) {
            return value == null || value.isEmpty() ? null : RSAUtils.encrypt(value);
        }

        private java.util.List<String> validateAll(HostServerConfig config) {
            java.util.List<String> errors = new java.util.ArrayList<>();
            String error = validateHost(config.getEnv(), config.getIp(), config.getPort(), config.getUsername(),
                    resolvedPassword(config), config.getBaseDir(), config.getBackupDir(), config.getAuthType(),
                    config.getPrivateKeyPath());
            if (error != null) {
                errors.add(error);
            }
            error = validateChannel(config.isAgentChannel(), config.hasJumpConfig(), config.getJumpHost(),
                    config.getJumpPort(), config.getJumpUsername(), jumpKeyAuthRadio.isSelected(),
                    resolvedJumpPassword(config), config.getJumpPrivateKeyPath(), config.getAgentRelayUrl(),
                    config.getAgentId(), resolvedAgentToken(config));
            if (error != null) {
                errors.add(error);
            }
            error = validateHookTimeout(hookTimeoutField.getText());
            if (error != null) {
                errors.add(error);
            }
            return errors;
        }

        private String validateConnection(HostServerConfig config) {
            String error = validateHost(config.getEnv(), config.getIp(), config.getPort(), config.getUsername(),
                    resolvedPassword(config), "/valid", "/valid", config.getAuthType(), config.getPrivateKeyPath());
            if (error == null) {
                error = validateChannel(config.isAgentChannel(), config.hasJumpConfig(), config.getJumpHost(),
                        config.getJumpPort(), config.getJumpUsername(), jumpKeyAuthRadio.isSelected(),
                        resolvedJumpPassword(config), config.getJumpPrivateKeyPath(), config.getAgentRelayUrl(),
                        config.getAgentId(), resolvedAgentToken(config));
            }
            return error;
        }

        private String resolvedPassword(HostServerConfig config) {
            if (config.isKeyAuth()) {
                return "";
            }
            return passwordField.getText().isEmpty() && (isEdit || copyFrom != null)
                    ? secretSource().getPassword() : passwordField.getText();
        }

        private String resolvedJumpPassword(HostServerConfig config) {
            if (jumpKeyAuthRadio.isSelected()) {
                return "";
            }
            return jumpPasswordField.getText().isEmpty() && (isEdit || copyFrom != null)
                    ? secretSource().getJumpPassword() : jumpPasswordField.getText();
        }

        private String resolvedAgentToken(HostServerConfig config) {
            return agentTokenField.getText().isEmpty() && (isEdit || copyFrom != null)
                    ? secretSource().getAgentToken() : agentTokenField.getText();
        }

        private Control errorControl(HostServerConfig config, String error) {
            if (error.equals(Messages.get("host.validate.baseDir")) || error.equals(Messages.get("host.validate.placeholder"))) {
                return config.getBaseDir().startsWith("/") && !config.getBaseDir().contains("${")
                        ? backupDirField : baseDirField;
            }
            if (error.equals(Messages.get("host.validate.backupDir"))) {
                return backupDirField;
            }
            if (error.equals(Messages.get("host.validate.hookTimeout"))) {
                return hookTimeoutField;
            }
            if (error.equals(Messages.get("host.validate.port")) || error.equals(Messages.get("host.validate.portRange"))) {
                return portField;
            }
            if (error.equals(Messages.get("host.validate.username"))) {
                return usernameField;
            }
            if (error.equals(Messages.get("host.validate.password"))) {
                return passwordField;
            }
            if (error.equals(Messages.get("host.validate.keyPath"))) {
                return keyPathField;
            }
            if (error.equals(Messages.get("host.validate.jumpHost"))) {
                return jumpHostField;
            }
            if (error.equals(Messages.get("host.validate.jumpPort")) || error.equals(Messages.get("host.validate.jumpPortRange"))) {
                return jumpPortField;
            }
            if (error.equals(Messages.get("host.validate.jumpUsername"))) {
                return jumpUsernameField;
            }
            if (error.equals(Messages.get("host.validate.jumpPassword"))) {
                return jumpPasswordField;
            }
            if (error.equals(Messages.get("host.validate.jumpKeyPath"))) {
                return jumpKeyPathField;
            }
            if (error.equals(Messages.get("host.validate.relayUrl"))) {
                return relayUrlField;
            }
            if (error.equals(Messages.get("host.validate.agentId"))) {
                return agentIdField;
            }
            if (error.equals(Messages.get("host.validate.agentToken"))) {
                return agentTokenField;
            }
            return ipField;
        }

        private void validateControl(Control control) {
            HostServerConfig config = buildConfig();
            String error = null;
            if (control == ipField && config.getIp().isEmpty()) {
                error = Messages.get("host.validate.ip");
            } else if ((control == portField || control == jumpPortField) && !validPort(
                    control == portField ? config.getPort() : config.getJumpPort())) {
                error = Messages.get("host.validate.portRange");
            } else if (control == usernameField && config.getUsername().isEmpty()) {
                error = Messages.get("host.validate.username");
            } else if (control == passwordField && !config.isKeyAuth() && resolvedPassword(config).isEmpty()) {
                error = Messages.get("host.validate.password");
            } else if (control == keyPathField && config.isKeyAuth() && config.getPrivateKeyPath().isEmpty()) {
                error = Messages.get("host.validate.keyPath");
            } else if (control == baseDirField && !config.getBaseDir().startsWith("/")) {
                error = Messages.get("host.validate.baseDir");
            } else if (control == backupDirField && !config.getBackupDir().startsWith("/")) {
                error = Messages.get("host.validate.backupDir");
            } else if (control == relayUrlField && config.isAgentChannel() && !validRelay(config.getAgentRelayUrl())) {
                error = Messages.get("host.validate.relayUrl");
            } else if (control == agentIdField && config.isAgentChannel() && config.getAgentId().isEmpty()) {
                error = Messages.get("host.validate.agentId");
            } else if (control == agentTokenField && config.isAgentChannel() && resolvedAgentToken(config).isEmpty()) {
                error = Messages.get("host.validate.agentToken");
            } else if (control == hookTimeoutField) {
                error = validateHookTimeout(hookTimeoutField.getText());
            }
            if (error == null && (control == jumpHostField || control == jumpUsernameField
                    || control == jumpPasswordField || control == jumpKeyPathField)) {
                error = validateChannel(false, config.hasJumpConfig(), config.getJumpHost(), config.getJumpPort(),
                        config.getJumpUsername(), jumpKeyAuthRadio.isSelected(), resolvedJumpPassword(config),
                        config.getJumpPrivateKeyPath(), "", "", "");
            }
            if (error == null) {
                clearError(control);
            } else {
                setError(control, error);
            }
        }

        private void showFormError(String message, Control target, int tabIndex) {
            formErrorLabel.setText(message);
            tabPane.getSelectionModel().select(tabIndex);
            if (target != null) {
                setError(target, message);
                target.requestFocus();
                if (target instanceof TextField textField) {
                    textField.selectAll();
                }
            }
        }

        private void setError(Control control, String message) {
            Label label = errorLabels.get(control);
            if (label != null) {
                label.setText(message);
                label.setVisible(true);
                label.setManaged(true);
            }
            control.pseudoClassStateChanged(EasyTheme.ERROR, true);
        }

        private void clearError(Control control) {
            Label label = errorLabels.get(control);
            if (label != null) {
                label.setVisible(false);
                label.setManaged(false);
            }
            control.pseudoClassStateChanged(EasyTheme.ERROR, false);
            formErrorLabel.setText("");
        }

        /** 状态标签统一切换语义样式类，避免与旧状态并存 */
        private void setStatusClass(Label label, String styleClass) {
            label.getStyleClass().removeAll("text-error", "text-success", "text-secondary", "text-warning");
            label.getStyleClass().add(styleClass);
        }

        private void requestClose(WindowEvent event) {
            if (!dirty) {
                if (event != null) {
                    dialog.close();
                } else {
                    dialog.close();
                }
                return;
            }
            if (event != null) {
                event.consume();
            }
            Alert alert = com.easy.deploy.ui.component.common.EasyAlert.create(Alert.AlertType.CONFIRMATION);
            alert.initOwner(dialog);
            alert.setTitle(Messages.get("host.unsaved.title"));
            alert.setHeaderText(null);
            alert.setContentText(Messages.get("host.unsaved.message"));
            ButtonType keepEditing = new ButtonType(Messages.get("host.unsaved.keepEditing"), ButtonBar.ButtonData.CANCEL_CLOSE);
            ButtonType discard = new ButtonType(Messages.get("host.unsaved.discard"), ButtonBar.ButtonData.OK_DONE);
            alert.getButtonTypes().setAll(keepEditing, discard);
            Optional<ButtonType> result = alert.showAndWait();
            if (result.isPresent() && result.get() == discard) {
                dirty = false;
                dialog.close();
            }
        }
    }

    static String defaultBaseDir(String username) {
        return "/export/home/" + trim(username);
    }

    static String defaultBackupDir(String username) {
        return defaultBaseDir(username) + "/backup";
    }

    static String trim(String value) {
        return value == null ? "" : value.trim();
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private static TextFormatter<Integer> integerFormatter(int defaultValue) {
        return new TextFormatter<>(new IntegerStringConverter(), defaultValue, change -> {
            if (change.getControlNewText().isEmpty()) {
                return change;
            }
            try {
                Integer.parseInt(change.getControlNewText());
                return change;
            } catch (NumberFormatException e) {
                return null;
            }
        });
    }

    static String validateHost(String env, String ip, String port, String username, String password,
                               String baseDir, String backupDir) {
        return validateHost(env, ip, port, username, password, baseDir, backupDir,
                HostServerConfig.AUTH_TYPE_PASSWORD, null);
    }

    static String validateHost(String env, String ip, String port, String username, String password,
                               String baseDir, String backupDir, String authType, String privateKeyPath) {
        if (env == null || env.isBlank()) {
            return Messages.get("host.validate.noGroup");
        }
        if (ip.isEmpty()) {
            return Messages.get("host.validate.ip");
        }
        try {
            int portNumber = Integer.parseInt(port);
            if (portNumber < 1 || portNumber > 65535) {
                return Messages.get("host.validate.portRange");
            }
        } catch (NumberFormatException e) {
            return Messages.get("host.validate.port");
        }
        if (username.isEmpty()) {
            return Messages.get("host.validate.username");
        }
        if (HostServerConfig.AUTH_TYPE_KEY.equals(authType)) {
            if (privateKeyPath == null || privateKeyPath.isEmpty()) {
                return Messages.get("host.validate.keyPath");
            }
        } else if (password == null || password.isEmpty()) {
            return Messages.get("host.validate.password");
        }
        if (!baseDir.startsWith("/")) {
            return Messages.get("host.validate.baseDir");
        }
        if (!backupDir.startsWith("/")) {
            return Messages.get("host.validate.backupDir");
        }
        if (baseDir.contains("${") || backupDir.contains("${")) {
            return Messages.get("host.validate.placeholder");
        }
        return null;
    }

    static String validateChannel(boolean agentChannel, boolean jumpEnabled,
                                  String jumpHost, String jumpPort, String jumpUsername,
                                  boolean jumpKeyAuth, String jumpPassword, String jumpKeyPath,
                                  String relayUrl, String agentId, String agentToken) {
        if (jumpEnabled) {
            if (jumpHost.isEmpty()) {
                return Messages.get("host.validate.jumpHost");
            }
            try {
                int portNumber = Integer.parseInt(jumpPort);
                if (portNumber < 1 || portNumber > 65535) {
                    return Messages.get("host.validate.jumpPortRange");
                }
            } catch (NumberFormatException e) {
                return Messages.get("host.validate.jumpPort");
            }
            if (jumpUsername.isEmpty()) {
                return Messages.get("host.validate.jumpUsername");
            }
            if (jumpKeyAuth) {
                if (jumpKeyPath == null || jumpKeyPath.isEmpty()) {
                    return Messages.get("host.validate.jumpKeyPath");
                }
            } else if (jumpPassword == null || jumpPassword.isEmpty()) {
                return Messages.get("host.validate.jumpPassword");
            }
        }
        if (agentChannel) {
            if (!validRelay(relayUrl)) {
                return Messages.get("host.validate.relayUrl");
            }
            if (agentId.isEmpty()) {
                return Messages.get("host.validate.agentId");
            }
            if (agentToken == null || agentToken.isEmpty()) {
                return Messages.get("host.validate.agentToken");
            }
        }
        return null;
    }

    static String validateHookTimeout(String value) {
        try {
            return Integer.parseInt(trim(value)) > 0 ? null : Messages.get("host.validate.hookTimeout");
        } catch (NumberFormatException e) {
            return Messages.get("host.validate.hookTimeout");
        }
    }

    private static boolean validPort(String value) {
        try {
            int port = Integer.parseInt(value);
            return port >= 1 && port <= 65535;
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean validRelay(String value) {
        return value != null && (value.startsWith("http://") || value.startsWith("https://")) && !value.isBlank();
    }
}
