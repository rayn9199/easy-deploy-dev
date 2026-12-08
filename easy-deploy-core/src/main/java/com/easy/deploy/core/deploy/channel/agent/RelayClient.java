package com.easy.deploy.core.deploy.channel.agent;

import com.easy.deploy.core.deploy.channel.RemoteChannelException;
import com.easy.deploy.core.i18n.Messages;

import java.io.UnsupportedEncodingException;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Relay 任务队列的桌面端 HTTP 客户端（桌面端投递任务并轮询结果）。
 * 协议与 easy-deploy-agent 模块共享：application/x-www-form-urlencoded 表单 + X-Easy-Token 认证。
 * 表单编解码与 agent 模块的 Protocol 类逻辑一致（刻意保持 agent 模块零依赖，不互相引用）。
 */
public class RelayClient {

    /** Relay 认证头 */
    public static final String HEADER_TOKEN = "X-Easy-Token";

    /** 轮询间隔（毫秒） */
    private static final long POLL_INTERVAL_MS = 200;

    private final HttpClient http;

    public RelayClient() {
        http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
    }

    /**
     * 任务执行结果
     */
    public static class TaskResult {
        public String status;
        public int exitCode;
        public String message = "";
        public Map<String, String> fields = new LinkedHashMap<>();
        public byte[] content;
    }

    /**
     * 连通性检查（校验 relay 可达且 token 正确）
     */
    public boolean ping(String relayUrl, String token) {
        try {
            HttpResponse<String> response = http.send(request(relayUrl + "/ping", token)
                    .GET().build(), HttpResponse.BodyHandlers.ofString());
            return response.statusCode() == 200 && "pong".equals(response.body());
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 查询 agent 注册表：agentId -> 最近心跳时间（毫秒）
     */
    public Map<String, Long> agents(String relayUrl, String token) {
        try {
            HttpResponse<String> response = http.send(request(relayUrl + "/agents", token)
                    .GET().build(), HttpResponse.BodyHandlers.ofString());
            Map<String, String> fields = decode(response.body());
            Map<String, Long> result = new LinkedHashMap<>();
            int count = (int) parseLong(fields.get("count"), 0);
            for (int i = 0; i < count; i++) {
                result.put(fields.get("id" + i), parseLong(fields.get("seen" + i), 0));
            }
            return result;
        } catch (Exception e) {
            throw new RemoteChannelException(Messages.get("channel.agentPollFailed", e.getMessage()), e);
        }
    }

    /**
     * 投递任务；content 非空时经 /content 通道附带字节内容，返回任务ID
     */
    public String submitTask(String relayUrl, String token, String agentId, String type,
                             Map<String, String> params, byte[] content) {
        Map<String, String> fields = new LinkedHashMap<>(params);
        fields.put("agent", agentId);
        fields.put("type", type);
        fields.put("hasContent", String.valueOf(content != null));
        try {
            HttpResponse<String> created = http.send(request(relayUrl + "/tasks", token)
                    .POST(HttpRequest.BodyPublishers.ofString(encode(fields)))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .build(), HttpResponse.BodyHandlers.ofString());
            checkStatus(created.statusCode(), created.body());
            String taskId = created.body().trim();
            if (content != null) {
                HttpResponse<String> uploaded = http.send(request(relayUrl + "/tasks/" + taskId + "/content", token)
                        .POST(HttpRequest.BodyPublishers.ofByteArray(content))
                        .build(), HttpResponse.BodyHandlers.ofString());
                checkStatus(uploaded.statusCode(), uploaded.body());
            }
            return taskId;
        } catch (RemoteChannelException e) {
            throw e;
        } catch (Exception e) {
            throw new RemoteChannelException(Messages.get("channel.agentTaskFailed", type, e.getMessage()), e);
        }
    }

    /**
     * 轮询等待任务结果（直至 SUCCESS/FAILED 或超时）
     */
    public TaskResult awaitResult(String relayUrl, String token, String taskId, long timeoutMs) {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (true) {
            try {
                HttpResponse<String> response = http.send(request(relayUrl + "/tasks/" + taskId, token)
                        .GET().build(), HttpResponse.BodyHandlers.ofString());
                Map<String, String> fields = decode(response.body());
                String status = fields.get("status");
                if ("SUCCESS".equals(status) || "FAILED".equals(status)) {
                    TaskResult result = new TaskResult();
                    result.status = status;
                    result.exitCode = (int) parseLong(fields.get("exitCode"), -1);
                    result.message = fields.getOrDefault("message", "");
                    for (Map.Entry<String, String> entry : fields.entrySet()) {
                        if (entry.getKey().startsWith("f.")) {
                            result.fields.put(entry.getKey().substring(2), entry.getValue());
                        }
                    }
                    if ("true".equals(fields.get("hasResultContent"))) {
                        HttpResponse<byte[]> content = http.send(request(relayUrl + "/tasks/" + taskId + "/resultContent", token)
                                .GET().build(), HttpResponse.BodyHandlers.ofByteArray());
                        result.content = content.body();
                    }
                    return result;
                }
                if (System.currentTimeMillis() > deadline) {
                    throw new RemoteChannelException(Messages.get("channel.agentResultTimeout", timeoutMs / 1000));
                }
                Thread.sleep(POLL_INTERVAL_MS);
            } catch (RemoteChannelException e) {
                throw e;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new RemoteChannelException(Messages.get("channel.agentResultTimeout", timeoutMs / 1000), e);
            } catch (Exception e) {
                throw new RemoteChannelException(Messages.get("channel.agentPollFailed", e.getMessage()), e);
            }
        }
    }

    private HttpRequest.Builder request(String url, String token) {
        return HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(60))
                .header(HEADER_TOKEN, token);
    }

    private static void checkStatus(int code, String body) {
        if (code < 200 || code >= 300) {
            throw new RemoteChannelException("relay returned " + code + ": " + body);
        }
    }

    private static String encode(Map<String, String> fields) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> entry : fields.entrySet()) {
            if (sb.length() > 0) {
                sb.append('&');
            }
            sb.append(urlEncode(entry.getKey())).append('=').append(urlEncode(entry.getValue()));
        }
        return sb.toString();
    }

    private static Map<String, String> decode(String body) {
        Map<String, String> fields = new LinkedHashMap<>();
        if (body == null || body.isEmpty()) {
            return fields;
        }
        for (String pair : body.split("&")) {
            int eq = pair.indexOf('=');
            if (eq <= 0) {
                continue;
            }
            fields.put(urlDecode(pair.substring(0, eq)), urlDecode(pair.substring(eq + 1)));
        }
        return fields;
    }

    private static String urlEncode(String value) {
        try {
            return URLEncoder.encode(value == null ? "" : value, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String urlDecode(String value) {
        try {
            return URLDecoder.decode(value, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static long parseLong(String value, long fallback) {
        try {
            return value == null ? fallback : Long.parseLong(value);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
