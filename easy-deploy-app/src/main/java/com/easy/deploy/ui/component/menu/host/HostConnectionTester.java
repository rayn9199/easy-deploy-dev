package com.easy.deploy.ui.component.menu.host;

import com.easy.deploy.core.deploy.channel.RemoteSessionFactory;
import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.easy.deploy.core.ssh.EasySshClient;
import com.easy.deploy.util.SpringContextUtil;
import javafx.application.Platform;

import java.util.function.Consumer;

final class HostConnectionTester {
    private HostConnectionTester() {
    }

    static void test(HostServerConfig config, Consumer<String> resultCallback) {
        Thread thread = new Thread(() -> {
            String error = null;
            try {
                if (config.isAgentChannel()) {
                    RemoteSessionFactory channelFactory = SpringContextUtil.getBean(RemoteSessionFactory.class);
                    error = channelFactory.testAgentChannel(config);
                } else {
                    EasySshClient sshClient = SpringContextUtil.getBean(EasySshClient.class);
                    sshClient.closeQuietly(sshClient.openSession(config));
                }
            } catch (Exception e) {
                error = rootMessage(e);
            }
            String result = error;
            Platform.runLater(() -> resultCallback.accept(result));
        });
        thread.setDaemon(true);
        thread.start();
    }

    static String rootMessage(Throwable error) {
        Throwable root = error;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        String message = root.getMessage();
        return message == null ? root.getClass().getSimpleName() : message;
    }
}
