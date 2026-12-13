package com.easy.deploy.ui.component.common;

import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.core.ssh.EasySshClient;
import javafx.application.Platform;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 未知主机密钥确认对话框（TOFU）。
 * SSH 连接在工作线程发起，对话框须在 FX 线程展示并阻塞等待用户选择。
 */
public final class HostKeyTrustDialog {

    private HostKeyTrustDialog() {
    }

    /**
     * 注册为全局未知主机密钥处理器（应用启动时调用一次）
     */
    public static void register() {
        EasySshClient.setUnknownHostKeyCallback(HostKeyTrustDialog::confirm);
    }

    static boolean confirm(String host, String keyAlgorithm, String sha256Fingerprint) {
        if (Platform.isFxApplicationThread()) {
            return showDialog(host, keyAlgorithm, sha256Fingerprint);
        }
        AtomicBoolean trusted = new AtomicBoolean(false);
        CountDownLatch latch = new CountDownLatch(1);
        Platform.runLater(() -> {
            try {
                trusted.set(showDialog(host, keyAlgorithm, sha256Fingerprint));
            } finally {
                latch.countDown();
            }
        });
        try {
            latch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
        return trusted.get();
    }

    private static boolean showDialog(String host, String keyAlgorithm, String sha256Fingerprint) {
        Alert alert = EasyAlert.create(Alert.AlertType.CONFIRMATION);
        alert.setTitle(Messages.get("host.keyTrust.title"));
        alert.setHeaderText(null);
        alert.setContentText(Messages.get("host.keyTrust.message", host, keyAlgorithm, sha256Fingerprint));
        // 明确按钮文案；取消为默认选择，Enter 不会误信任
        ButtonType cancelButton = new ButtonType(Messages.get("common.cancel"),
                javafx.scene.control.ButtonBar.ButtonData.CANCEL_CLOSE);
        ButtonType trustButton = new ButtonType(Messages.get("host.keyTrust.trust"),
                javafx.scene.control.ButtonBar.ButtonData.OK_DONE);
        alert.getButtonTypes().setAll(cancelButton, trustButton);
        ((javafx.scene.control.Button) alert.getDialogPane().lookupButton(cancelButton)).setDefaultButton(true);
        ((javafx.scene.control.Button) alert.getDialogPane().lookupButton(trustButton)).setDefaultButton(false);
        return alert.showAndWait().filter(trustButton::equals).isPresent();
    }
}
