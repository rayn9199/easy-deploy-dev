package com.easy.deploy.ui.component.menu.host;

import com.easy.deploy.core.deploy.channel.RemoteSessionFactory;
import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.easy.deploy.core.ssh.EasySshClient;
import com.easy.deploy.core.ssh.HostKeyNegotiationException;
import com.easy.deploy.util.SpringContextUtil;
import com.jcraft.jsch.Session;
import javafx.concurrent.Task;

import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

final class HostConnectionTester {
    record Failure(String message, HostKeyNegotiationException hostKeyError) {
        static Failure from(Exception error) {
            if (error instanceof HostKeyNegotiationException mismatch) {
                return new Failure(mismatch.getMessage(), mismatch);
            }
            return new Failure(rootMessage(error), null);
        }
    }

    private HostConnectionTester() {
    }

    /**
     * 可取消的连接测试句柄：取消时同时取消底层任务并关闭已建立的 SSH 会话。
     */
    interface Handle {
        void cancel();
    }

    /**
     * 启动连接测试，回调在 FX Application Thread 触发。
     * 取消后回调不会再触发；调用方需用测试代数保护过期结果。
     */
    static Handle test(HostServerConfig config, Consumer<Failure> resultCallback) {
        AtomicReference<Session> currentSession = new AtomicReference<>();
        Task<Failure> task = new Task<>() {
            @Override
            protected Failure call() {
                try {
                    if (config.isAgentChannel()) {
                        RemoteSessionFactory channelFactory = SpringContextUtil.getBean(RemoteSessionFactory.class);
                        String error = channelFactory.testAgentChannel(config);
                        return error == null ? null : new Failure(error, null);
                    }
                    EasySshClient sshClient = SpringContextUtil.getBean(EasySshClient.class);
                    Session session = sshClient.openSession(config);
                    currentSession.set(session);
                    sshClient.closeQuietly(session);
                    return null;
                } catch (Exception e) {
                    if (isCancelled()) {
                        return null;
                    }
                    return Failure.from(e);
                }
            }
        };
        task.setOnSucceeded(event -> {
            if (!task.isCancelled()) {
                resultCallback.accept(task.getValue());
            }
        });
        task.setOnCancelled(event -> {
            // 取消路径不触发结果回调，避免覆盖“未测试/配置已修改”状态
        });
        Thread thread = new Thread(task, "host-connection-test");
        thread.setDaemon(true);
        thread.start();
        return () -> {
            Session session = currentSession.get();
            if (session != null) {
                try {
                    session.disconnect();
                } catch (Exception ignored) {
                }
            }
            task.cancel();
        };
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
