package com.easy.deploy.mcp.network;

import com.easy.deploy.mcp.network.McpApi.Access;
import com.easy.deploy.mcp.network.McpApi.Client;
import com.easy.deploy.mcp.network.McpApi.Gateway;
import com.easy.deploy.mcp.network.McpApi.Settings;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.NullNode;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Semaphore;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Stateless MCP Streamable HTTP transport. Each POST has its own authentication and JSON response. */
public final class McpHttpServer implements AutoCloseable {
    private static final int MAX_JSON = 1024 * 1024;
    private static final String LATEST = "2025-11-25";
    private static final Set<String> VERSIONS = Set.of(LATEST, "2025-06-18", "2025-03-26");
    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS, DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY);

    static {
        JSON.getFactory().setStreamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(64).build());
    }

    private final Access access;
    private final Gateway gateway;
    private final Semaphore requests = new Semaphore(8);
    private HttpServer server;
    private ThreadPoolExecutor workers;

    public McpHttpServer(Access access, Gateway gateway) {
        this.access = access;
        this.gateway = gateway;
    }

    public synchronized void start(Settings settings, char[] password) throws Exception {
        if (running()) throw new IllegalStateException("MCP is already running");
        McpStore.validate(settings);
        HttpServer listener = settings.local() ? HttpServer.create() : https(settings, password);
        // Leave capacity to answer overloads with 503. Never queue delayed deployments.
        var pool = new ThreadPoolExecutor(0, 16, 30, TimeUnit.SECONDS, new SynchronousQueue<>(),
                Thread.ofPlatform().daemon().name("easy-mcp-http-", 0).factory());
        try {
            listener.createContext("/", exchange -> handle(exchange, settings));
            listener.setExecutor(pool);
            listener.bind(new InetSocketAddress(settings.bindAddress(), settings.port()), 16);
            listener.start();
            server = listener;
            workers = pool;
        } catch (Exception failure) {
            listener.stop(0);
            pool.shutdownNow();
            throw failure;
        }
    }

    private static HttpsServer https(Settings settings, char[] password) throws Exception {
        if (password == null || password.length == 0) {
            throw new IllegalArgumentException("A PKCS#12 password is required for LAN access");
        }
        KeyStore keys = KeyStore.getInstance("PKCS12");
        try (var input = Files.newInputStream(Path.of(settings.keyStore()))) {
            keys.load(input, password);
        }
        boolean hasKey = false;
        for (String alias : Collections.list(keys.aliases())) {
            if (keys.entryInstanceOf(alias, KeyStore.PrivateKeyEntry.class)) {
                hasKey = true;
                break;
            }
        }
        if (!hasKey) throw new IllegalArgumentException("PKCS#12 must contain a private key and certificate");
        KeyManagerFactory factory = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        factory.init(keys, password);
        SSLContext tls = SSLContext.getInstance("TLS");
        tls.init(factory.getKeyManagers(), null, null);
        HttpsServer listener = HttpsServer.create();
        listener.setHttpsConfigurator(new HttpsConfigurator(tls));
        return listener;
    }

    public synchronized boolean running() {
        return server != null;
    }

    @Override
    public synchronized void close() {
        if (server == null) return;
        server.stop(0);
        workers.shutdownNow();
        workers = null;
        server = null;
    }

    private void handle(HttpExchange exchange, Settings settings) throws IOException {
        try (exchange) {
            exchange.getResponseHeaders().set("Cache-Control", "no-store");
            exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
            if (!requests.tryAcquire()) {
                send(exchange, 503, Map.of("error", "Server busy"));
                return;
            }
            try {
                dispatch(exchange, settings);
            } finally {
                requests.release();
            }
        }
    }

    private void dispatch(HttpExchange exchange, Settings settings) throws IOException {
        long started = System.nanoTime();
        Headers headers = exchange.getRequestHeaders();
        String authority = settings.bindAddress() + ":" + settings.port();
        String origin = (settings.local() ? "http://" : "https://") + authority;
        if (!authority.equals(single(headers, "Host")) ||
                headers.containsKey("Origin") && !origin.equals(single(headers, "Origin"))) {
            send(exchange, 403, Map.of("error", "Invalid host or origin"));
            return;
        }
        var uri = exchange.getRequestURI();
        boolean upload = "/upload".equals(uri.getRawPath());
        if (uri.isAbsolute() || uri.getRawAuthority() != null ||
                !upload && (!"/mcp".equals(uri.getRawPath()) || uri.getRawQuery() != null)) {
            send(exchange, 404, Map.of("error", "Unknown endpoint"));
            return;
        }
        if (!"POST".equals(exchange.getRequestMethod())) {
            exchange.getResponseHeaders().set("Allow", "POST");
            send(exchange, 405, null);
            return;
        }

        String auth = single(headers, "Authorization");
        Client client = auth.regionMatches(true, 0, "Bearer ", 0, 7) && auth.length() > 7 && auth.length() <= 512
                ? access.authenticate(auth.substring(7)) : null;
        if (client == null) {
            access.audit("", "authenticate", "denied", elapsed(started));
            exchange.getResponseHeaders().set("WWW-Authenticate", "Bearer realm=\"EasyDeploy\"");
            send(exchange, 401, Map.of("error", "Invalid or missing bearer token"));
            return;
        }

        // Only server-defined operation names and outcomes reach the audit log.
        String operation = upload ? "upload" : "mcp";
        Reply reply;
        try {
            String type = single(headers, "Content-Type").split(";", 2)[0].trim();
            if (!(upload ? "application/octet-stream" : "application/json").equalsIgnoreCase(type)
                    || headers.containsKey("Content-Encoding")) {
                reply = failure(415, "Unsupported content type or encoding");
            } else if (headers.containsKey("Content-Length") && Long.parseLong(single(headers, "Content-Length"))
                    > (upload ? McpFiles.MAX_FILE_BYTES : MAX_JSON)) {
                reply = failure(413, "Request too large");
            } else if (upload) {
                reply = upload(exchange, client);
            } else if (headers.containsKey("MCP-Protocol-Version")
                    && !VERSIONS.contains(single(headers, "MCP-Protocol-Version"))) {
                reply = failure(400, "Unsupported MCP protocol version");
            } else {
                reply = rpc(exchange, client);
            }
        } catch (SecurityException denied) {
            reply = failure(403, "Permission denied");
        } catch (Exception unexpected) {
            reply = failure(500, "Request failed");
        }
        access.audit(client.id(), reply.operation() == null ? operation : reply.operation(), reply.outcome(), elapsed(started));
        send(exchange, reply.status(), reply.body());
    }

    private Reply upload(HttpExchange exchange, Client client) throws Exception {
        String query = exchange.getRequestURI().getRawQuery();
        if (query == null || !query.startsWith("filename=") || query.length() <= 9 || query.contains("&")) {
            return failure(400, "Expected ?filename=<URL-encoded name>");
        }
        try {
            String filename = URLDecoder.decode(query.substring(9), StandardCharsets.UTF_8);
            return new Reply(200, gateway.upload(client, filename, exchange.getRequestBody()), "upload", "ok");
        } catch (IllegalArgumentException invalid) {
            return failure(400, "Invalid file name, content or upload limit");
        }
    }

    private Reply rpc(HttpExchange exchange, Client client) throws IOException {
        byte[] bytes = exchange.getRequestBody().readNBytes(MAX_JSON + 1);
        if (bytes.length > MAX_JSON) return failure(413, "Request too large");
        JsonNode request;
        try {
            request = JSON.readTree(bytes);
        } catch (JsonProcessingException invalid) {
            return error(400, NullNode.instance, -32700, "Parse error");
        }
        JsonNode id = request.path("id");
        String method = request.path("method").textValue();
        JsonNode params = request.path("params");
        if (!"2.0".equals(request.path("jsonrpc").textValue()) || method == null ||
                !(id.isMissingNode() || id.isTextual() || id.isIntegralNumber()) ||
                request.has("result") || request.has("error")) {
            return error(400, NullNode.instance, -32600, "Invalid request");
        }
        // A notification must never trigger an unacknowledged tool execution.
        if (id.isMissingNode()) return new Reply(202, null, "notification", "ok");
        if (!params.isMissingNode() && !params.isObject()) return error(200, id, -32602, "Invalid params");
        return switch (method) {
            case "initialize" -> {
                String requested = params.path("protocolVersion").textValue();
                if (requested == null) yield error(200, id, -32602, "Missing protocolVersion");
                yield result(id, method, Map.of(
                        "protocolVersion", VERSIONS.contains(requested) ? requested : LATEST,
                        "capabilities", Map.of("tools", Map.of("listChanged", false)),
                        "serverInfo", Map.of("name", "EasyDeploy", "version", "0.1")));
            }
            case "ping" -> result(id, method, Map.of());
            case "tools/list" -> result(id, method, Map.of("tools", gateway.tools(client)));
            case "tools/call" -> call(id, params, client);
            default -> error(200, id, -32601, "Method not found");
        };
    }

    private Reply call(JsonNode id, JsonNode params, Client client) {
        String name = params.path("name").textValue();
        JsonNode args = params.path("arguments");
        if (name == null || !(args.isMissingNode() || args.isObject())) {
            return error(200, id, -32602, "Expected tool name and object arguments");
        }
        if (gateway.tools(client).stream().noneMatch(tool -> name.equals(tool.get("name")))) {
            return error(200, id, -32602, "Unknown or unavailable tool");
        }
        String text;
        String outcome;
        try {
            Map<String, Object> values = args.isMissingNode() ? Map.of() : JSON.convertValue(args, new TypeReference<>() {});
            Object value = gateway.call(client, name, values);
            text = value instanceof String string ? string : JSON.writeValueAsString(value);
            outcome = value instanceof Map<?, ?> map && Boolean.FALSE.equals(map.get("success")) ? "error" : "ok";
        } catch (SecurityException denied) {
            text = denied.getMessage() == null ? "Permission denied" : denied.getMessage();
            outcome = "denied";
        } catch (Exception failure) {
            text = "Tool execution failed";
            outcome = "error";
        }
        var result = Map.of("content", List.of(Map.of("type", "text", "text", text)), "isError", !"ok".equals(outcome));
        return new Reply(200, Map.of("jsonrpc", "2.0", "id", id, "result", result), name, outcome);
    }

    private record Reply(int status, Object body, String operation, String outcome) {}

    private static Reply result(JsonNode id, String method, Object result) {
        return new Reply(200, Map.of("jsonrpc", "2.0", "id", id, "result", result), method, "ok");
    }

    private static Reply error(int status, JsonNode id, int code, String message) {
        return new Reply(status, Map.of("jsonrpc", "2.0", "id", id, "error", Map.of("code", code, "message", message)),
                "mcp", "error");
    }

    private static Reply failure(int status, String message) {
        return new Reply(status, Map.of("error", message), null, status == 403 ? "denied" : "error");
    }

    private static String single(Headers headers, String key) {
        List<String> values = headers.get(key);
        return values != null && values.size() == 1 ? values.getFirst() : "";
    }

    private static long elapsed(long started) {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
    }

    private static void send(HttpExchange exchange, int status, Object body) throws IOException {
        if (status >= 400) exchange.getResponseHeaders().set("Connection", "close");
        if (body == null) {
            exchange.sendResponseHeaders(status, -1);
            return;
        }
        byte[] bytes = JSON.writeValueAsBytes(body);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
    }
}
