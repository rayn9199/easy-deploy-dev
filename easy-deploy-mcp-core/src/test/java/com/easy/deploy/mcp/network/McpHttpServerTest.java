package com.easy.deploy.mcp.network;

import com.easy.deploy.mcp.network.McpApi.Access;
import com.easy.deploy.mcp.network.McpApi.Client;
import com.easy.deploy.mcp.network.McpApi.Gateway;
import com.easy.deploy.mcp.network.McpApi.Role;
import com.easy.deploy.mcp.network.McpApi.Settings;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.InputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class McpHttpServerTest implements Access, Gateway {
    private static final String PING = """
            {"jsonrpc":"2.0","id":1,"method":"ping"}
            """;
    private static final String CALL = """
            {"jsonrpc":"2.0","id":"x","method":"tools/call","params":{"name":"probe","arguments":{"hostId":1}}}
            """;
    private final List<String> history = new CopyOnWriteArrayList<>();
    private final McpHttpServer server = new McpHttpServer(this, this);
    private final HttpClient http = HttpClient.newHttpClient();
    private final ObjectMapper json = new ObjectMapper();
    private final AtomicInteger calls = new AtomicInteger();
    private volatile boolean revoked;
    private volatile CountDownLatch started;
    private final CountDownLatch release = new CountDownLatch(1);
    private Settings settings;
    private URI uri;

    @BeforeEach
    void start() throws Exception {
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            settings = new Settings("127.0.0.1", socket.getLocalPort(), false, "");
        }
        uri = URI.create(settings.endpoint());
        server.start(settings, null);
    }

    @AfterEach
    void stop() {
        release.countDown();
        server.close();
        http.close();
    }

    @Test
    void statelessLifecycleAndToolCalls() throws Exception {
        String init = """
                {"jsonrpc":"2.0","id":0,"method":"initialize","params":{"protocolVersion":"2025-06-18"}}
                """;
        var response = send(post(init).header("Origin", "http://" + uri.getAuthority()));
        assertEquals(200, response.statusCode());
        var result = json.readTree(response.body()).path("result");
        assertEquals("2025-06-18", result.path("protocolVersion").asText());
        assertTrue(result.path("capabilities").has("tools"));
        assertTrue(response.headers().firstValue("Mcp-Session-Id").isEmpty());
        assertEquals(202, send(post("""
                {"jsonrpc":"2.0","method":"notifications/initialized"}
                """)).statusCode());
        var list = json.readTree(send(post(PING.replace("ping", "tools/list"))).body());
        assertEquals("probe", list.at("/result/tools/0/name").asText());
        var call = json.readTree(send(post(CALL).header("MCP-Protocol-Version", "2025-06-18")).body());
        assertEquals("x", call.get("id").asText());
        assertFalse(call.at("/result/isError").booleanValue());
        assertEquals(1, json.readTree(call.at("/result/content/0/text").textValue()).get("hostId").intValue());
        assertTrue(history.contains("id/probe/ok"));
        revoked = true;
        assertEquals(401, send(post(CALL)).statusCode());
        assertEquals(1, calls.get());
    }

    @Test
    void rejectsUntrustedOrAmbiguousRequestsBeforeToolExecution() throws Exception {
        assertEquals(405, send(HttpRequest.newBuilder(uri).GET()).statusCode());
        assertEquals(403, send(post(CALL).header("Origin", "https://outside.invalid")).statusCode());
        assertEquals(401, send(post(CALL).setHeader("Authorization", "Bearer wrong")).statusCode());
        assertEquals(401, send(post(CALL).header("Authorization", "Bearer second")).statusCode());
        assertEquals(404, send(post(CALL).uri(uri.resolve("/mcp?token=secret"))).statusCode());
        assertEquals(400, send(post(CALL).header("MCP-Protocol-Version", "unknown")).statusCode());
        assertEquals(415, send(post(CALL).setHeader("Content-Type", "text/plain")).statusCode());
        assertEquals(413, send(post(" ".repeat(1024 * 1024 + 1))).statusCode());
        assertEquals(400, send(post(CALL + PING)).statusCode());
        assertEquals(400, send(post(CALL.replace("\"hostId\":1", "\"hostId\":1,\"hostId\":2"))).statusCode());
        assertEquals(202, send(post(CALL.replace("\"id\":\"x\",", ""))).statusCode());
        var unknown = send(post(CALL.replace("probe", "secret")));
        assertEquals(-32602, json.readTree(unknown.body()).at("/error/code").asInt());
        assertEquals(0, calls.get());
        assertFalse(history.toString().contains("secret"));
    }

    @Test
    void authenticatedUploadIsSeparateFromJsonRpc() throws Exception {
        var request = post("data").uri(uri.resolve("/upload?filename=build%201.jar"))
                .setHeader("Content-Type", "application/octet-stream");
        var response = send(request);
        assertEquals(200, response.statusCode());
        assertEquals("file-1", json.readTree(response.body()).get("fileId").textValue());
        assertEquals(List.of("id/upload/ok"), history);
        assertEquals(401, send(request.setHeader("Authorization", "Bearer wrong")).statusCode());
    }

    @Test
    void busyServerDoesNotQueueToolCalls() throws Exception {
        started = new CountDownLatch(8);
        for (int i = 0; i < 8; i++) {
            http.sendAsync(post(CALL).build(), HttpResponse.BodyHandlers.discarding());
        }
        try {
            assertTrue(started.await(10, TimeUnit.SECONDS));
            assertEquals(503, send(post(CALL)).statusCode());
            assertEquals(8, calls.get());
        } finally {
            release.countDown();
        }
    }

    @Test
    void refusesUnsafeBindingsAndCanRestart(@TempDir Path folder) throws Exception {
        assertTrue(server.running());
        assertThrows(IllegalStateException.class, () -> server.start(settings, null));
        server.close();
        server.close();
        assertFalse(server.running());
        var any = new Settings("0.0.0.0", settings.port(), false, "");
        assertThrows(IllegalArgumentException.class, () -> server.start(any, null));
        var invalidKey = Files.writeString(folder.resolve("test.p12"), "invalid");
        var lan = new Settings("192.168.1.2", settings.port(), false, invalidKey.toString());
        assertThrows(IllegalArgumentException.class, () -> server.start(lan, null));
        assertThrows(java.io.IOException.class, () -> server.start(lan, "pass".toCharArray()));
        assertFalse(server.running());
        server.start(settings, null);
        assertEquals(200, send(post(PING)).statusCode());
    }

    private HttpRequest.Builder post(String body) {
        return HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(10))
                .header("Accept", "application/json, text/event-stream")
                .header("Authorization", "Bearer secret").header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body));
    }

    private HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    @Override public Client authenticate(String token) {
        return "secret".equals(token) && !revoked ? new Client("id", "test", Role.READ_ONLY, Set.of(1), "", "") : null;
    }

    @Override public boolean active(Client client) { return !revoked; }

    @Override public void audit(String client, String operation, String result, long durationMs) {
        history.add(client + "/" + operation + "/" + result);
    }

    @Override public List<Map<String, Object>> tools(Client client) {
        return List.of(Map.of("name", "probe", "inputSchema", Map.of("type", "object")));
    }

    @Override public Object call(Client client, String name, Map<String, Object> args) throws InterruptedException {
        calls.incrementAndGet();
        if (started != null) {
            started.countDown();
            release.await(15, TimeUnit.SECONDS);
        }
        return args;
    }

    @Override public Map<String, Object> upload(Client client, String filename, InputStream body) throws Exception {
        assertEquals("build 1.jar", filename);
        assertArrayEquals(new byte[]{'d', 'a', 't', 'a'}, body.readAllBytes());
        return Map.of("fileId", "file-1");
    }
}
