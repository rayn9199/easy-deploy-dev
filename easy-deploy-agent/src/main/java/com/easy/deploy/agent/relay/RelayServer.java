package com.easy.deploy.agent.relay;

import com.easy.deploy.agent.protocol.Protocol;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;

/**
 * 部署任务中继服务：桌面端与目标机 agent 双方出网可达的轻量任务队列。
 * 桌面端投递任务，agent 长轮询认领执行并回报结果；双方仅凭预共享 token 认证。
 * 任务为易碎状态（内存保存，完成 30 分钟、挂起 1 小时后清理），重启丢失可重建。
 */
public class RelayServer implements AutoCloseable {

    /** 已完成任务保留时长（毫秒） */
    private static final long FINISHED_TASK_TTL_MS = 30L * 60 * 1000;
    /** 未完成任务保留时长（毫秒） */
    private static final long PENDING_TASK_TTL_MS = 60L * 60 * 1000;

    private final HttpServer server;
    private final String token;
    private final Map<String, Task> tasks = new ConcurrentHashMap<>();
    private final Map<String, Long> agentLastSeen = new ConcurrentHashMap<>();
    private final Object taskMonitor = new Object();
    private final ScheduledExecutorService cleanup;

    public RelayServer(String bind, int port, String token) throws IOException {
        this.token = token;
        server = HttpServer.create(new InetSocketAddress(bind, port), 0);
        server.createContext("/", this::handle);
        server.setExecutor(Executors.newCachedThreadPool(daemonThreadFactory("relay-http")));
        server.start();
        cleanup = Executors.newSingleThreadScheduledExecutor(daemonThreadFactory("relay-cleanup"));
        cleanup.scheduleWithFixedDelay(this::evict, 60, 60, TimeUnit.SECONDS);
        log("relay listening on " + server.getAddress());
    }

    public int getPort() {
        return server.getAddress().getPort();
    }

    public Map<String, Long> agentRegistry() {
        return agentLastSeen;
    }

    @Override
    public void close() {
        cleanup.shutdownNow();
        server.stop(0);
    }

    /**
     * 部署任务（内存态）
     */
    public static class Task {
        public String id;
        public String agentId;
        public String type;
        public Map<String, String> params = new LinkedHashMap<>();
        public byte[] content;
        public String status = Protocol.STATUS_PENDING;
        public int exitCode = -1;
        public String message = "";
        public Map<String, String> fields = new LinkedHashMap<>();
        public byte[] resultContent;
        public long createdAt = System.currentTimeMillis();
        public long finishedAt;
    }

    private void handle(HttpExchange exchange) throws IOException {
        try {
            String givenToken = exchange.getRequestHeaders().getFirst(Protocol.HEADER_TOKEN);
            if (token != null && !token.isEmpty() && !token.equals(givenToken)) {
                send(exchange, 401, "invalid token");
                return;
            }
            route(exchange);
        } catch (Exception e) {
            send(exchange, 500, "internal error: " + e.getMessage());
        } finally {
            exchange.close();
        }
    }

    private void route(HttpExchange exchange) throws IOException {
        String method = exchange.getRequestMethod();
        String[] segments = exchange.getRequestURI().getPath().split("/");
        // segments[0] 为空（以 / 开头），实际段从 1 开始
        if (segments.length == 2 && "ping".equals(segments[1]) && "GET".equals(method)) {
            send(exchange, 200, "pong");
            return;
        }
        if (segments.length == 3 && "agents".equals(segments[1]) && "heartbeat".equals(segments[2]) && "POST".equals(method)) {
            Map<String, String> params = Protocol.decode(readBody(exchange));
            String agent = params.get("agent");
            if (agent == null || agent.isEmpty()) {
                send(exchange, 400, "agent is required");
                return;
            }
            agentLastSeen.put(agent, System.currentTimeMillis());
            send(exchange, 200, "ok");
            return;
        }
        if (segments.length == 2 && "agents".equals(segments[1]) && "GET".equals(method)) {
            Map<String, String> fields = new LinkedHashMap<>();
            fields.put("count", String.valueOf(agentLastSeen.size()));
            int i = 0;
            for (Map.Entry<String, Long> entry : agentLastSeen.entrySet()) {
                fields.put("id" + i, entry.getKey());
                fields.put("seen" + i, String.valueOf(entry.getValue()));
                i++;
            }
            send(exchange, 200, Protocol.encode(fields));
            return;
        }
        if (segments.length >= 2 && "tasks".equals(segments[1])) {
            handleTasks(exchange, method, segments);
            return;
        }
        send(exchange, 404, "not found");
    }

    private void handleTasks(HttpExchange exchange, String method, String[] segments) throws IOException {
        // POST /tasks：创建任务（agent,type,其余作为任务参数）
        if (segments.length == 2 && "POST".equals(method)) {
            Map<String, String> params = Protocol.decode(readBody(exchange));
            String agent = params.remove("agent");
            String type = params.remove("type");
            boolean hasContent = "true".equals(params.remove("hasContent"));
            if (agent == null || type == null || agent.isEmpty() || type.isEmpty()) {
                send(exchange, 400, "agent and type are required");
                return;
            }
            Task task = new Task();
            task.id = UUID.randomUUID().toString();
            task.agentId = agent;
            task.type = type;
            task.params = params;
            // 附带内容的任务先保持草稿态，内容上传完成才转为可认领，避免agent读到空内容
            task.status = hasContent ? Protocol.STATUS_DRAFT : Protocol.STATUS_PENDING;
            tasks.put(task.id, task);
            synchronized (taskMonitor) {
                taskMonitor.notifyAll();
            }
            send(exchange, 200, task.id);
            return;
        }
        // GET /tasks/pending?agent=X&wait=N：长轮询取该 agent 的待处理任务
        if (segments.length == 3 && "pending".equals(segments[2]) && "GET".equals(method)) {
            Map<String, String> query = Protocol.decode(exchange.getRequestURI().getRawQuery());
            String agent = query.get("agent");
            long waitSeconds = parseLong(query.get("wait"), 0);
            Task pending = awaitPending(agent, waitSeconds * 1000);
            if (pending == null) {
                send(exchange, 204, "");
                return;
            }
            Map<String, String> fields = new LinkedHashMap<>();
            fields.put("id", pending.id);
            fields.put("type", pending.type);
            fields.putAll(pending.params);
            fields.put("hasContent", String.valueOf(pending.content != null));
            send(exchange, 200, Protocol.encode(fields));
            return;
        }
        // /tasks/{id} 与 /tasks/{id}/content|claim|result|resultContent
        if (segments.length >= 3) {
            String id = segments[2];
            Task task = tasks.get(id);
            if (task == null) {
                send(exchange, 404, "task not found");
                return;
            }
            if (segments.length == 3 && "GET".equals(method)) {
                Map<String, String> fields = new LinkedHashMap<>();
                fields.put("status", task.status);
                fields.put("exitCode", String.valueOf(task.exitCode));
                fields.put("message", task.message);
                fields.put("hasResultContent", String.valueOf(task.resultContent != null));
                for (Map.Entry<String, String> entry : task.fields.entrySet()) {
                    fields.put("f." + entry.getKey(), entry.getValue());
                }
                send(exchange, 200, Protocol.encode(fields));
                return;
            }
            if (segments.length == 4 && "content".equals(segments[3]) && "GET".equals(method)) {
                send(exchange, 200, task.content != null ? task.content : new byte[0]);
                return;
            }
            if (segments.length == 4 && "resultContent".equals(segments[3]) && "GET".equals(method)) {
                send(exchange, 200, task.resultContent != null ? task.resultContent : new byte[0]);
                return;
            }
            if (segments.length == 4 && "content".equals(segments[3]) && "POST".equals(method)) {
                task.content = readBodyBytes(exchange);
                synchronized (taskMonitor) {
                    if (Protocol.STATUS_DRAFT.equals(task.status)) {
                        task.status = Protocol.STATUS_PENDING;
                    }
                    taskMonitor.notifyAll();
                }
                send(exchange, 200, "ok");
                return;
            }
            if (segments.length == 4 && "resultContent".equals(segments[3]) && "POST".equals(method)) {
                task.resultContent = readBodyBytes(exchange);
                send(exchange, 200, "ok");
                return;
            }
            if (segments.length == 4 && "claim".equals(segments[3]) && "POST".equals(method)) {
                Map<String, String> query = Protocol.decode(exchange.getRequestURI().getRawQuery());
                String agent = query.get("agent");
                synchronized (task) {
                    if (Protocol.STATUS_PENDING.equals(task.status) && task.agentId.equals(agent)) {
                        task.status = Protocol.STATUS_CLAIMED;
                        send(exchange, 200, "claimed");
                        return;
                    }
                }
                send(exchange, 409, "task already taken");
                return;
            }
            if (segments.length == 4 && "result".equals(segments[3]) && "POST".equals(method)) {
                Map<String, String> params = Protocol.decode(readBody(exchange));
                synchronized (task) {
                    task.status = params.getOrDefault("status",
                            "0".equals(params.get("exitCode")) ? Protocol.STATUS_SUCCESS : Protocol.STATUS_FAILED);
                    task.exitCode = (int) parseLong(params.get("exitCode"), -1);
                    task.message = params.getOrDefault("message", "");
                    task.finishedAt = System.currentTimeMillis();
                    for (Map.Entry<String, String> entry : params.entrySet()) {
                        if (entry.getKey().startsWith("f.")) {
                            task.fields.put(entry.getKey().substring(2), entry.getValue());
                        }
                    }
                }
                send(exchange, 200, "ok");
                return;
            }
        }
        send(exchange, 404, "not found");
    }

    /**
     * 长轮询等待该 agent 的待处理任务；waitMs<=0 时不等待
     */
    private Task awaitPending(String agent, long waitMs) {
        long deadline = System.currentTimeMillis() + waitMs;
        synchronized (taskMonitor) {
            while (true) {
                for (Task task : tasks.values()) {
                    if (Protocol.STATUS_PENDING.equals(task.status) && task.agentId.equals(agent)) {
                        return task;
                    }
                }
                long remaining = deadline - System.currentTimeMillis();
                if (remaining <= 0) {
                    return null;
                }
                try {
                    taskMonitor.wait(remaining);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return null;
                }
            }
        }
    }

    /**
     * 清理过期任务：已完成 30 分钟、未完成 1 小时
     */
    private void evict() {
        long now = System.currentTimeMillis();
        tasks.values().removeIf(task -> {
            boolean finished = Protocol.STATUS_SUCCESS.equals(task.status)
                    || Protocol.STATUS_FAILED.equals(task.status);
            long ttl = finished ? FINISHED_TASK_TTL_MS : PENDING_TASK_TTL_MS;
            return now - (finished ? task.finishedAt : task.createdAt) > ttl;
        });
    }

    private static byte[] readBody(HttpExchange exchange) throws IOException {
        return readBodyBytes(exchange);
    }

    private static byte[] readBodyBytes(HttpExchange exchange) throws IOException {
        try (InputStream in = exchange.getRequestBody()) {
            byte[] buffer = new byte[8192];
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            int len;
            while ((len = in.read(buffer)) != -1) {
                out.write(buffer, 0, len);
            }
            return out.toByteArray();
        }
    }

    private static void send(HttpExchange exchange, int code, String text) throws IOException {
        send(exchange, code, text.getBytes(StandardCharsets.UTF_8));
    }

    private static void send(HttpExchange exchange, int code, byte[] body) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=utf-8");
        exchange.sendResponseHeaders(code, code == 204 ? -1 : body.length);
        if (code != 204) {
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        }
    }

    private static long parseLong(String value, long fallback) {
        try {
            return value == null ? fallback : Long.parseLong(value);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static ThreadFactory daemonThreadFactory(String name) {
        return runnable -> {
            Thread thread = new Thread(runnable, name);
            thread.setDaemon(true);
            return thread;
        };
    }

    private static void log(String message) {
        System.out.println("[relay] " + message);
    }
}
