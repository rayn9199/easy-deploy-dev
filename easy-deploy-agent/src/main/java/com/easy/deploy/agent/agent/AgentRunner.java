package com.easy.deploy.agent.agent;

import com.easy.deploy.agent.protocol.Protocol;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 部署 agent：长轮询 relay 认领任务并执行，回报结果。
 * 仅需出网访问 relay，适合目标网段完全不可直连（堡垒机禁止转发）的场景。
 */
public class AgentRunner implements AutoCloseable {

    /** agent 配置 */
    public static class AgentConfig {
        public String relayUrl;
        public String token;
        public String agentId;
        public List<Path> roots;
        public int pollIntervalSeconds = 2;
        public int heartbeatSeconds = 30;
    }

    private final AgentConfig config;
    private final TaskExecutor executor;
    private volatile boolean running = true;
    private Thread heartbeatThread;

    public AgentRunner(AgentConfig config) {
        this.config = config;
        this.executor = new TaskExecutor(config.roots);
    }

    /**
     * 主循环：心跳 + 长轮询认领任务
     */
    public void run() {
        log("agent " + config.agentId + " polling " + config.relayUrl + " roots=" + config.roots);
        startHeartbeat();
        try {
            while (running) {
                try {
                    pollOnce();
                } catch (Exception e) {
                    log("poll error: " + e.getMessage() + ", retrying in " + config.pollIntervalSeconds + "s");
                    sleep(config.pollIntervalSeconds * 1000L);
                }
            }
        } finally {
            if (heartbeatThread != null) {
                heartbeatThread.interrupt();
            }
        }
        log("agent stopped");
    }

    @Override
    public void close() {
        running = false;
    }

    /**
     * 一次长轮询：取任务、认领、执行、回报
     */
    private void pollOnce() throws IOException {
        HttpResult result = httpGet("/tasks/pending?agent=" + urlEncode(config.agentId)
                + "&wait=30", 40000);
        if (result.code == 204) {
            sleep(config.pollIntervalSeconds * 1000L);
            return;
        }
        check(result);
        Map<String, String> task = Protocol.decode(result.body);
        String id = task.get("id");
        String type = task.get("type");
        byte[] content = "true".equals(task.get("hasContent")) ? httpGetBytes("/tasks/" + id + "/content") : null;
        HttpResult claim = httpPost("/tasks/" + id + "/claim?agent=" + urlEncode(config.agentId), new byte[0]);
        if (claim.code != 200) {
            log("task " + id + " already taken, skipped");
            return;
        }
        log("executing task " + id + " " + type);
        task.remove("id");
        task.remove("type");
        task.remove("hasContent");
        TaskExecutor.Result execution = executor.execute(type, task, content);
        if (execution.stdout != null) {
            httpPost("/tasks/" + id + "/resultContent", execution.stdout);
        }
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("status", execution.exitCode == 0 ? Protocol.STATUS_SUCCESS : Protocol.STATUS_FAILED);
        fields.put("exitCode", String.valueOf(execution.exitCode));
        fields.put("message", execution.message);
        for (Map.Entry<String, String> entry : execution.fields.entrySet()) {
            fields.put("f." + entry.getKey(), entry.getValue());
        }
        httpPost("/tasks/" + id + "/result", Protocol.encode(fields).getBytes("UTF-8"));
        log("task " + id + " done, exitCode=" + execution.exitCode);
    }

    private void startHeartbeat() {
        heartbeatThread = new Thread(() -> {
            while (running) {
                try {
                    httpPost("/agents/heartbeat", Protocol.encode(singleField("agent", config.agentId)).getBytes("UTF-8"));
                } catch (Exception e) {
                    log("heartbeat failed: " + e.getMessage());
                }
                sleep(config.heartbeatSeconds * 1000L);
            }
        }, "agent-heartbeat");
        heartbeatThread.setDaemon(true);
        heartbeatThread.start();
    }

    private static Map<String, String> singleField(String key, String value) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put(key, value);
        return fields;
    }

    /**
     * HTTP GET，返回状态码与响应体
     */
    private HttpResult httpGet(String path, int readTimeoutMs) throws IOException {
        HttpURLConnection connection = open(path);
        connection.setConnectTimeout(10000);
        connection.setReadTimeout(readTimeoutMs);
        return new HttpResult(connection.getResponseCode(), readAll(connection));
    }

    private byte[] httpGetBytes(String path) throws IOException {
        HttpResult result = httpGet(path, 60000);
        check(result);
        return result.body;
    }

    private HttpResult httpPost(String path, byte[] body) throws IOException {
        HttpURLConnection connection = open(path);
        connection.setRequestMethod("POST");
        connection.setConnectTimeout(10000);
        connection.setReadTimeout(60000);
        connection.setDoOutput(true);
        connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
        try (OutputStream out = connection.getOutputStream()) {
            out.write(body);
        }
        return new HttpResult(connection.getResponseCode(), readAll(connection));
    }

    private HttpURLConnection open(String path) throws IOException {
        URL url = new URL(config.relayUrl + path);
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setRequestProperty(Protocol.HEADER_TOKEN, config.token);
        return connection;
    }

    private static byte[] readAll(HttpURLConnection connection) throws IOException {
        InputStream in = connection.getResponseCode() >= 400
                ? connection.getErrorStream() : connection.getInputStream();
        if (in == null) {
            return new byte[0];
        }
        try (InputStream stream = in) {
            byte[] buffer = new byte[8192];
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            int len;
            while ((len = stream.read(buffer)) != -1) {
                out.write(buffer, 0, len);
            }
            return out.toByteArray();
        }
    }

    private static void check(HttpResult result) throws IOException {
        if (result.code < 200 || result.code >= 300) {
            throw new IOException("relay returned " + result.code + ": "
                    + new String(result.body, "UTF-8"));
        }
    }

    private static String urlEncode(String value) {
        try {
            return URLEncoder.encode(value, "UTF-8");
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void log(String message) {
        System.out.println("[agent] " + message);
    }

    /** HTTP 响应（状态码+字节内容） */
    private static class HttpResult {
        final int code;
        final byte[] body;

        HttpResult(int code, byte[] body) {
            this.code = code;
            this.body = body;
        }
    }
}
