package com.easy.deploy.ui.component.menu.host;

import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.core.reader.beans.config.EasyHostHookConfig;
import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.easy.deploy.core.reader.manager.MultiEnvManager;
import com.easy.deploy.core.reader.security.RSAUtils;
import javafx.geometry.Insets;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.util.converter.IntegerStringConverter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;

/**
 * 服务器新增/编辑对话框（密码/私钥认证、钩子配置、测试连接）
 */
class HostEditDialog {
    private static final Logger log = LoggerFactory.getLogger(HostEditDialog.class);

    private final Stage ownerStage;
    private final Stage parentStage;
    private final MultiEnvManager multiEnvManager;
    private final HostHookConfigStore hookConfigStore;
    private final Runnable refreshCallback;
    private final Runnable hostChangedCallback;

    HostEditDialog(Stage ownerStage, Stage parentStage, MultiEnvManager multiEnvManager,
                   HostHookConfigStore hookConfigStore, Runnable refreshCallback, Runnable hostChangedCallback) {
        this.ownerStage = ownerStage;
        this.parentStage = parentStage;
        this.multiEnvManager = multiEnvManager;
        this.hookConfigStore = hookConfigStore;
        this.refreshCallback = refreshCallback;
        this.hostChangedCallback = hostChangedCallback;
    }

    void popupHostPan(boolean isEdit, HostServerConfig selectedHost, String title, boolean noGroups) {
        // 服务器必须属于一个分组（easy_host.env 不能为空）
        if (!isEdit && (title == null || title.isBlank())) {
            EasyHostSettingMenu.showAlert(this.parentStage, Alert.AlertType.WARNING, Messages.get("common.tip"),
                    noGroups ? Messages.get("host.validate.noGroupYet")
                            : Messages.get("host.validate.noGroup"));
            return;
        }
        if (isEdit && selectedHost == null) {
            EasyHostSettingMenu.showAlert(this.parentStage, Alert.AlertType.WARNING, Messages.get("common.tip"), Messages.get("host.validate.selectHost"));
            return;
        }
        // 创建一个新的窗口（Stage）
        Stage settingsStage = new Stage();

        // 设置窗口的标题
        settingsStage.setTitle(title);

        // 设置窗口为模态窗口（阻塞主窗口的交互）
        settingsStage.initModality(Modality.WINDOW_MODAL);
        settingsStage.initOwner(ownerStage); // 设置父窗口为主窗口

        // 设置界面的内容
        VBox layout = new VBox(10);
        layout.setStyle("-fx-padding: 20; -fx-alignment: center;");

        // 创建网格布局
        GridPane gridPane = new GridPane();
        gridPane.setPadding(new Insets(20));
        gridPane.setHgap(10);
        gridPane.setVgap(10);

        int row = 0;

        // 添加控件
        Label repoNameLabel = new Label(Messages.get("host.form.name"));
        TextField hostNameTextField = new TextField();
        gridPane.add(repoNameLabel, 0, row);
        gridPane.add(hostNameTextField, 1, row);
        if (isEdit) {
            hostNameTextField.setText(selectedHost.getDisplayName());
        }
        row ++;

        Label ipLabel = new Label(Messages.get("host.form.ip"));
        TextField hostIPTextField = new TextField();
        gridPane.add(ipLabel, 0, row);
        gridPane.add(hostIPTextField, 1, row);
        if (isEdit) {
            hostIPTextField.setText(selectedHost.getIp());
        }
        row ++;

        Label portLabel = new Label(Messages.get("host.form.port"));
        TextField portTextField = new TextField();

        portTextField.setTextFormatter(new TextFormatter<>(new IntegerStringConverter(), 22, change -> {
            // 如果输入为空，允许（用于删除）
            if (change.getControlNewText().isEmpty()) {
                return change;
            }

            // 尝试解析为整数
            try {
                Integer.parseInt(change.getControlNewText());
                return change;  // 合法输入，允许
            } catch (NumberFormatException e) {
                return null;    // 非法输入，拒绝
            }
        }));
        gridPane.add(portLabel, 0, row);
        gridPane.add(portTextField, 1, row);
        if (isEdit) {
            portTextField.setText(selectedHost.getPort());
        }
        row ++;

        Label usernameLabel = new Label(Messages.get("host.form.username"));
        TextField usernameField = new TextField();
        gridPane.add(usernameLabel, 0, row);
        gridPane.add(usernameField, 1, row);
        if (isEdit) {
            usernameField.setText(selectedHost.getUsername());
        }
        row ++;

        // 认证方式：密码 / 私钥
        Label authTypeLabel = new Label(Messages.get("host.form.authType"));
        RadioButton passwordAuthRadio = new RadioButton(Messages.get("host.form.authPassword"));
        RadioButton keyAuthRadio = new RadioButton(Messages.get("host.form.authKey"));
        ToggleGroup authTypeGroup = new ToggleGroup();
        passwordAuthRadio.setToggleGroup(authTypeGroup);
        keyAuthRadio.setToggleGroup(authTypeGroup);
        HBox authTypeBox = new HBox(15, passwordAuthRadio, keyAuthRadio);
        gridPane.add(authTypeLabel, 0, row);
        gridPane.add(authTypeBox, 1, row);
        row ++;

        Label passwordLabel = new Label(Messages.get("host.form.password"));
        PasswordField passwordField = new PasswordField();
        passwordField.setMinWidth(300);
        Label passwordHint = new Label();
        passwordHint.setStyle("-fx-text-fill: #bd0c0c;");
        gridPane.add(passwordLabel, 0, row);
        gridPane.add(passwordField, 1, row);
        row ++;

        // 私钥文件路径 + 浏览
        Label keyPathLabel = new Label(Messages.get("host.form.keyPath"));
        TextField keyPathField = new TextField();
        keyPathField.setMinWidth(300);
        Button keyPathBrowseButton = new Button(Messages.get("host.form.keyPathBrowse"));
        HBox keyPathBox = new HBox(8, keyPathField, keyPathBrowseButton);
        gridPane.add(keyPathLabel, 0, row);
        gridPane.add(keyPathBox, 1, row);
        keyPathBrowseButton.setOnAction(event -> {
            FileChooser chooser = new FileChooser();
            String current = trim(keyPathField.getText());
            File startDir = !current.isEmpty() ? new File(current).getParentFile() : null;
            if (startDir == null || !startDir.isDirectory()) {
                startDir = new File(System.getProperty("user.home", "."));
            }
            chooser.setInitialDirectory(startDir);
            File chosen = chooser.showOpenDialog(settingsStage);
            if (chosen != null) {
                keyPathField.setText(chosen.getAbsolutePath());
            }
        });
        row ++;

        // 私钥口令（可空）
        Label passphraseLabel = new Label(Messages.get("host.form.passphrase"));
        PasswordField passphraseField = new PasswordField();
        passphraseField.setMinWidth(300);
        gridPane.add(passphraseLabel, 0, row);
        gridPane.add(passphraseField, 1, row);
        row ++;

        // 按认证方式切换密码/私钥相关行的可见性
        Runnable toggleAuthRows = () -> {
            boolean keyAuth = keyAuthRadio.isSelected();
            for (javafx.scene.Node node : new javafx.scene.Node[]{passwordLabel, passwordField}) {
                node.setVisible(!keyAuth);
                node.setManaged(!keyAuth);
            }
            for (javafx.scene.Node node : new javafx.scene.Node[]{keyPathLabel, keyPathBox, passphraseLabel, passphraseField}) {
                node.setVisible(keyAuth);
                node.setManaged(keyAuth);
            }
        };
        passwordAuthRadio.setOnAction(event -> toggleAuthRows.run());
        keyAuthRadio.setOnAction(event -> toggleAuthRows.run());

        if (isEdit) {
            keyAuthRadio.setSelected(selectedHost.isKeyAuth());
            passwordAuthRadio.setSelected(!selectedHost.isKeyAuth());
            String password = null;
            try {
                password = RSAUtils.decrypt(selectedHost.getPassword());
            } catch (Exception e) {
                log.error(Messages.log("host.log.decryptFailed"), e);
            }
            if (password != null) {
                passwordField.setText(password);
            } else if (!selectedHost.isKeyAuth()) {
                passwordHint.setText(Messages.get("host.form.passwordTampered"));
            }
            keyPathField.setText(selectedHost.getPrivateKeyPath() == null ? "" : selectedHost.getPrivateKeyPath());
            String passphrase = null;
            try {
                passphrase = RSAUtils.decrypt(selectedHost.getPassphrase());
            } catch (Exception e) {
                log.error(Messages.log("host.log.decryptFailed"), e);
            }
            if (passphrase != null) {
                passphraseField.setText(passphrase);
            }
        } else {
            passwordAuthRadio.setSelected(true);
        }
        toggleAuthRows.run();

        passwordField.textProperty().addListener((obs, oldValue, newValue) -> {
            passwordHint.setText("");
        });

        Label baseDirLabel = new Label(Messages.get("host.form.baseDir"));
        TextField baseDirField = new TextField();
        gridPane.add(baseDirLabel, 0, row);
        gridPane.add(baseDirField, 1, row);
        if (isEdit) {
            baseDirField.setText(selectedHost.getBaseDir());
        } else {
            baseDirField.setText("/export/home/${hostUser}");
        }
        row ++;

        Label backupDirLabel = new Label(Messages.get("host.form.backupDir"));
        TextField backupDirField = new TextField();
        gridPane.add(backupDirLabel, 0, row);
        gridPane.add(backupDirField, 1, row);
        if (isEdit) {
            backupDirField.setText(selectedHost.getBackupDir());
        } else {
            backupDirField.setText("/export/home/${hostUser}/backup");
        }
        row ++;

        // 编辑模式加载已保存的钩子配置
        EasyHostHookConfig savedHookConfig = null;
        if (isEdit) {
            savedHookConfig = hookConfigStore.loadHookConfig(selectedHost.getId());
        }

        // 增量同步开关（默认开启）：只上传有变化的文件
        Label incrementalSyncLabel = new Label(Messages.get("host.form.incrementalSync"));
        CheckBox incrementalSyncCheckBox = new CheckBox(Messages.get("host.form.incrementalSyncHint"));
        incrementalSyncCheckBox.setSelected(savedHookConfig == null || savedHookConfig.isIncrementalSyncEnabled());
        gridPane.add(incrementalSyncLabel, 0, row);
        gridPane.add(incrementalSyncCheckBox, 1, row);
        row ++;

        // 前置钩子：本地执行，备份前执行，失败中止部署
        Label preHookLabel = new Label(Messages.get("host.form.preHook"));
        TextField preHookField = new TextField();
        preHookField.setPromptText(Messages.get("host.form.preHookPrompt"));
        gridPane.add(preHookLabel, 0, row);
        gridPane.add(preHookField, 1, row);
        if (savedHookConfig != null && savedHookConfig.getPreHook() != null) {
            preHookField.setText(savedHookConfig.getPreHook());
        }
        row ++;

        // 后置钩子：远程SSH执行，全部文件上传完成后执行
        Label postHookLabel = new Label(Messages.get("host.form.postHook"));
        TextField postHookField = new TextField();
        postHookField.setPromptText(Messages.get("host.form.postHookPrompt"));
        gridPane.add(postHookLabel, 0, row);
        gridPane.add(postHookField, 1, row);
        if (savedHookConfig != null && savedHookConfig.getPostHook() != null) {
            postHookField.setText(savedHookConfig.getPostHook());
        }
        row ++;

        // 钩子超时时间（秒）
        Label hookTimeoutLabel = new Label(Messages.get("host.form.hookTimeout"));
        TextField hookTimeoutField = new TextField();
        hookTimeoutField.setText(String.valueOf(savedHookConfig != null
                ? savedHookConfig.getHookTimeoutSeconds() : EasyHostHookConfig.DEFAULT_TIMEOUT_SECONDS));
        hookTimeoutField.setTextFormatter(new TextFormatter<>(new IntegerStringConverter(),
                savedHookConfig != null ? savedHookConfig.getHookTimeoutSeconds() : EasyHostHookConfig.DEFAULT_TIMEOUT_SECONDS,
                change -> {
                    if (change.getControlNewText().isEmpty()) {
                        return change;
                    }
                    try {
                        Integer.parseInt(change.getControlNewText());
                        return change;
                    } catch (NumberFormatException e) {
                        return null;
                    }
                }));
        gridPane.add(hookTimeoutLabel, 0, row);
        gridPane.add(hookTimeoutField, 1, row);
        row ++;

        Button saveButton = new Button(Messages.get("common.saveSettings"));
        Button testButton = new Button(Messages.get("host.testConnection"));
        HBox actionButtons = new HBox(10, saveButton, testButton);
        gridPane.add(actionButtons, 1, row, 3, 1);

        testButton.setOnAction(event -> {
            HostServerConfig probe = new HostServerConfig();
            probe.setIp(trim(hostIPTextField.getText()));
            probe.setPort(trim(portTextField.getText()));
            probe.setUsername(trim(usernameField.getText()));
            probe.setAuthType(keyAuthRadio.isSelected()
                    ? HostServerConfig.AUTH_TYPE_KEY : HostServerConfig.AUTH_TYPE_PASSWORD);
            probe.setPassword(passwordField.getText());
            probe.setPrivateKeyPath(trim(keyPathField.getText()));
            probe.setPassphrase(passphraseField.getText());
            testButton.setDisable(true);
            Thread thread = new Thread(() -> {
                String error = null;
                try {
                    com.easy.deploy.core.ssh.EasySshClient sshClient =
                            com.easy.deploy.util.SpringContextUtil.getBean(com.easy.deploy.core.ssh.EasySshClient.class);
                    sshClient.closeQuietly(sshClient.openSession(probe));
                } catch (Exception e) {
                    error = rootMessage(e);
                }
                String result = error;
                javafx.application.Platform.runLater(() -> {
                    testButton.setDisable(false);
                    if (result == null) {
                        EasyHostSettingMenu.showAlert(settingsStage, Alert.AlertType.INFORMATION,
                                Messages.get("host.testConnection"), Messages.get("host.testConnection.ok"));
                    } else {
                        EasyHostSettingMenu.showAlert(settingsStage, Alert.AlertType.ERROR,
                                Messages.get("host.testConnection"), Messages.get("host.testConnection.failed", result));
                    }
                });
            });
            thread.setDaemon(true);
            thread.start();
        });

        saveButton.setOnAction(event -> {
            // 分组以打开窗口时选中的为准（窗口标题），编辑时以主机自身的分组为准
            String env = isEdit && selectedHost != null ? selectedHost.getEnv() : title;
            // 获取数据
            String hostname = trim(hostNameTextField.getText());
            String hostIP = trim(hostIPTextField.getText());
            String port = trim(portTextField.getText());
            String username = trim(usernameField.getText());
            boolean keyAuth = keyAuthRadio.isSelected();
            String authType = keyAuth ? HostServerConfig.AUTH_TYPE_KEY : HostServerConfig.AUTH_TYPE_PASSWORD;
            String password = passwordField.getText();
            String privateKeyPath = trim(keyPathField.getText());
            String passphrase = passphraseField.getText();
            String baseDir = trim(baseDirField.getText());
            String backupDir = trim(backupDirField.getText());

            String error = validateHost(env, hostIP, port, username, password, baseDir, backupDir,
                    authType, privateKeyPath);
            if (error != null) {
                EasyHostSettingMenu.showAlert(settingsStage, Alert.AlertType.WARNING, Messages.get("host.save.title"), error);
                return;
            }

            int hostId;
            try {
                String storedPassword = keyAuth ? null : RSAUtils.encrypt(password);
                String storedPassphrase = keyAuth && !passphrase.isEmpty() ? RSAUtils.encrypt(passphrase) : null;
                if (isEdit) {
                    multiEnvManager.updateHost(selectedHost.getId(), env, hostname, hostIP, Integer.parseInt(port), username, storedPassword, baseDir, backupDir, authType, privateKeyPath, storedPassphrase);
                    hostId = selectedHost.getId();
                } else {
                    multiEnvManager.addHost(env, hostname, hostIP, Integer.parseInt(port), username, storedPassword, baseDir, backupDir, authType, privateKeyPath, storedPassphrase);
                    // 新增后回查主机ID，用于保存钩子配置
                    hostId = hookConfigStore.findHostId(env, hostIP, username);
                }
            } catch (Exception e) {
                log.error(Messages.log("host.log.saveFailed"), env, hostIP, e);
                EasyHostSettingMenu.showAlert(settingsStage, Alert.AlertType.ERROR, Messages.get("common.saveFailed"), Messages.get("host.save.failed", rootMessage(e)));
                return;
            }
            // 保存钩子配置（前置/后置钩子、超时时间、增量同步开关）
            hookConfigStore.saveHookConfig(hostId, preHookField.getText(), postHookField.getText(),
                    hookTimeoutField.getText(), incrementalSyncCheckBox.isSelected());
            refreshCallback.run();
            hostChangedCallback.run();

            settingsStage.close();
            EasyHostSettingMenu.showAlert(this.parentStage, Alert.AlertType.INFORMATION, Messages.get("common.saveSuccess"), isEdit ? Messages.get("host.save.updated") : Messages.get("host.save.added"));
        });

        // 创建场景和设置
        Scene scene = new Scene(gridPane, 600, 480);

        Button closeButton = new Button(Messages.get("common.close"));
        closeButton.setOnAction(event -> settingsStage.close()); // 关闭设置窗口
        layout.getChildren().addAll( closeButton);

        // 创建场景并设置到窗口
        settingsStage.setScene(scene);

        // 显示设置窗口
        settingsStage.show();
    }

    static String trim(String value) {
        return value == null ? "" : value.trim();
    }

    /**
     * 校验服务器表单（密码认证），返回第一条错误信息，全部通过返回 null
     */
    static String validateHost(String env, String ip, String port, String username, String password,
                               String baseDir, String backupDir) {
        return validateHost(env, ip, port, username, password, baseDir, backupDir,
                HostServerConfig.AUTH_TYPE_PASSWORD, null);
    }

    /**
     * 校验服务器表单，返回第一条错误信息，全部通过返回 null
     * authType=key 时校验私钥路径而非密码
     */
    static String validateHost(String env, String ip, String port, String username, String password,
                               String baseDir, String backupDir, String authType, String privateKeyPath) {
        if (env == null || env.isBlank()) {
            return Messages.get("host.validate.noGroup");
        }
        if (ip.isEmpty()) {
            return Messages.get("host.validate.ip");
        }
        int portNumber;
        try {
            portNumber = Integer.parseInt(port);
        } catch (NumberFormatException e) {
            return Messages.get("host.validate.port");
        }
        if (portNumber < 1 || portNumber > 65535) {
            return Messages.get("host.validate.portRange");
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

    private static String rootMessage(Throwable e) {
        Throwable root = e;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        String message = root.getMessage();
        return message == null ? root.getClass().getSimpleName() : message;
    }
}
