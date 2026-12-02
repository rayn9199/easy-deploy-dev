package com.easy.deploy.core.deploy.hook;

import com.jcraft.jsch.ChannelExec;
import com.jcraft.jsch.Session;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * 部署钩子执行器
 * 前置钩子：本地执行（如 mvn package），失败中止部署
 * 后置钩子：远程SSH执行（如 systemctl restart xxx），失败只告警
 */
public class EasyHookExecutor {

    private static final Logger log = LoggerFactory.getLogger(EasyHookExecutor.class);

    /**
     * 本地执行前置钩子
     *
     * @param command        钩子命令
     * @param workDir        执行目录（本地仓库根目录）
     * @param timeoutSeconds 超时时间（秒）
     * @param outputConsumer 实时输出消费器（打印到日志面板），可为null
     * @return 执行结果
     */
    public static EasyHookResult executeLocal(String command, String workDir, int timeoutSeconds,
                                              Consumer<String> outputConsumer) {
        log.info("开始执行本地钩子: command={}, workDir={}, timeout={}s", command, workDir, timeoutSeconds);
        Process process = null;
        try {
            ProcessBuilder processBuilder = buildLocalProcess(command);
            if (workDir != null && !workDir.isEmpty()) {
                File dir = new File(workDir);
                if (dir.isDirectory()) {
                    processBuilder.directory(dir);
                } else {
                    log.warn("钩子执行目录不存在，使用默认目录: {}", workDir);
                }
            }
            processBuilder.redirectErrorStream(true);
            process = processBuilder.start();

            // Windows中文系统控制台默认GBK编码
            Charset consoleCharset = isWindows() ? Charset.forName("GBK") : StandardCharsets.UTF_8;
            // 单独线程读取输出，主线程负责超时控制，避免进程挂死时readLine永久阻塞
            StringBuilder output = new StringBuilder();
            Thread readerThread = startOutputReader(process.getInputStream(), consoleCharset, output, outputConsumer);

            boolean finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                readerThread.interrupt();
                log.error("本地钩子执行超时(>{}s): {}", timeoutSeconds, command);
                return EasyHookResult.failure(-1, output.toString(), "执行超时（超过" + timeoutSeconds + "秒）");
            }
            // 等待读线程收尾，收集剩余输出
            readerThread.join(2000);
            int exitCode = process.exitValue();
            if (exitCode == 0) {
                log.info("本地钩子执行成功: {}", command);
                return EasyHookResult.success(exitCode, output.toString());
            }
            log.error("本地钩子执行失败: command={}, exitCode={}", command, exitCode);
            return EasyHookResult.failure(exitCode, output.toString(), "退出码=" + exitCode);
        } catch (Exception e) {
            log.error("本地钩子执行异常: {}", command, e);
            return EasyHookResult.failure(-1, "", "执行异常: " + e.getMessage());
        } finally {
            if (process != null && process.isAlive()) {
                process.destroyForcibly();
            }
        }
    }

    /**
     * 远程SSH执行后置钩子
     *
     * @param session        已连接的SSH会话
     * @param command        钩子命令
     * @param timeoutSeconds 超时时间（秒）
     * @param outputConsumer 实时输出消费器（打印到日志面板），可为null
     * @return 执行结果
     */
    public static EasyHookResult executeRemote(Session session, String command, int timeoutSeconds,
                                               Consumer<String> outputConsumer) {
        log.info("开始执行远程钩子: command={}, timeout={}s", command, timeoutSeconds);
        ChannelExec exec = null;
        try {
            exec = (ChannelExec) session.openChannel("exec");
            exec.setCommand(command);
            exec.connect();

            // 单独线程读取输出，主线程负责超时控制
            StringBuilder output = new StringBuilder();
            Thread readerThread = startOutputReader(exec.getInputStream(), StandardCharsets.UTF_8, output, outputConsumer);

            long deadline = System.currentTimeMillis() + timeoutSeconds * 1000L;
            while (!exec.isClosed()) {
                if (System.currentTimeMillis() > deadline) {
                    readerThread.interrupt();
                    log.error("远程钩子执行超时(>{}s): {}", timeoutSeconds, command);
                    return EasyHookResult.failure(-1, output.toString(), "执行超时（超过" + timeoutSeconds + "秒）");
                }
                Thread.sleep(100);
            }
            // 等待读线程收尾，收集剩余输出
            readerThread.join(2000);

            int exitCode = exec.getExitStatus();
            if (exitCode == 0) {
                log.info("远程钩子执行成功: {}", command);
                return EasyHookResult.success(exitCode, output.toString());
            }
            log.error("远程钩子执行失败: command={}, exitCode={}", command, exitCode);
            return EasyHookResult.failure(exitCode, output.toString(), "退出码=" + exitCode);
        } catch (Exception e) {
            log.error("远程钩子执行异常: {}", command, e);
            return EasyHookResult.failure(-1, "", "执行异常: " + e.getMessage());
        } finally {
            if (exec != null && exec.isConnected()) {
                exec.disconnect();
            }
        }
    }

    /**
     * 启动输出读取线程，将进程/通道输出追加到output，并实时推送给消费器
     */
    private static Thread startOutputReader(InputStream in, Charset charset, StringBuilder output,
                                            Consumer<String> outputConsumer) {
        Thread readerThread = new Thread(() -> {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, charset))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    synchronized (output) {
                        output.append(line).append('\n');
                    }
                    if (outputConsumer != null) {
                        outputConsumer.accept(line);
                    }
                }
            } catch (Exception e) {
                log.debug("钩子输出读取结束: {}", e.getMessage());
            }
        });
        readerThread.setDaemon(true);
        readerThread.start();
        return readerThread;
    }

    /**
     * 构建本地命令执行进程（Windows使用cmd，其他系统使用sh）
     */
    private static ProcessBuilder buildLocalProcess(String command) {
        if (isWindows()) {
            return new ProcessBuilder("cmd", "/c", command);
        }
        return new ProcessBuilder("sh", "-c", command);
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase().contains("win");
    }
}
