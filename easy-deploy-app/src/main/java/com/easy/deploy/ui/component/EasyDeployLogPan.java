package com.easy.deploy.ui.component;

import com.easy.deploy.core.i18n.Messages;

import com.easy.deploy.core.deploy.executor.EasyFileDeployer;
import com.easy.deploy.core.deploy.executor.ZipFileUploader;
import javafx.application.Platform;
import javafx.scene.control.TextArea;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.easy.deploy.core.deploy.bean.EasyLogMessage;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.concurrent.LinkedBlockingQueue;

public class EasyDeployLogPan {
    private static final Logger log = LoggerFactory.getLogger(EasyDeployLogPan.class);

    private static final EasyDeployLogPan easyDeployLogPan = new EasyDeployLogPan();

    private final TextArea logArea;

    private final LinkedBlockingQueue<EasyLogMessage> queue;

    private static final SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");

    public static EasyDeployLogPan getInstance() {
        return easyDeployLogPan;
    }

    private EasyDeployLogPan() {
        queue = new LinkedBlockingQueue<>();
        logArea =  new TextArea();
        logArea.setEditable(true);
        logArea.setPromptText(Messages.get("ui.logPrompt"));
        logArea.setStyle("-fx-focus-color: transparent; -fx-font-family: 'Consolas', 'Menlo', 'Monaco', monospace;"); // 使用等宽字体
        EasyFileDeployer.addMessageListener(message -> {
            Object messageObj = message.getSource();
            if (messageObj instanceof EasyLogMessage) {
                queue.offer((EasyLogMessage)messageObj);
            }
        });
        ZipFileUploader.addMessageListener(message -> {
            Object messageObj = message.getSource();
            if (messageObj instanceof EasyLogMessage) {
                queue.offer((EasyLogMessage)messageObj);
            }
        });
        new Thread(this::printLogTask).start();
    }

    private void printLogTask() {
        while (true) {
            try {
                EasyLogMessage message = queue.take();
                Platform.runLater(() -> {
                    if (message.isLogTimestamp()) {
                        Calendar calendar = Calendar.getInstance();
                        Date time = calendar.getTime();
                        String timeStr = sdf.format(time);
                        logArea.appendText(timeStr + " " + message.getMessage() + "\n");
//                        log.info(timeStr + " " + message.getMessage());
                    } else {
                        logArea.appendText(message.getMessage() + "\n");
//                        log.info(message.getMessage());
                    }

                });
            } catch (Exception e) {
                log.error(Messages.log("ui.log.logTaskFailed"), e);
            }
        }
    }

    public void log(String message) {
        EasyLogMessage logMessage = new EasyLogMessage(message);
        queue.offer(logMessage);
    }

    public void logNoTimestamp(String message) {
        queue.offer(new EasyLogMessage(message, false));
    }

    public TextArea getLogArea() {
        return logArea;
    }
}
