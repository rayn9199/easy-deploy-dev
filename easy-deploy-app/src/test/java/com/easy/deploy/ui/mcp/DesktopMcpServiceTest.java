package com.easy.deploy.ui.mcp;

import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.easy.deploy.mcp.network.McpApi.Role;
import com.easy.deploy.mcp.network.McpApi.Settings;
import com.easy.deploy.mcp.security.EasyMcpSecurityGuard;
import com.easy.deploy.mcp.security.EasyMcpSecurityProperties;
import com.easy.deploy.mcp.service.EasyMcpHostService;
import com.easy.deploy.mcp.support.EasyMcpJson;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class DesktopMcpServiceTest {
    @TempDir Path home;

    @Test
    void desktopControlsListenerAndEnforcesClientScopeAcrossRestarts() throws Exception {
        var hosts = new EasyMcpHostService(null) {
            @Override public List<HostServerConfig> findAll() {
                return List.of(host(1, "visible-app"), host(2, "restricted-app"));
            }
        };
        var service = new DesktopMcpService(hosts, null, null, null,
                new EasyMcpSecurityGuard(new EasyMcpSecurityProperties()), home);
        try {
            service.autoStart();
            assertFalse(service.running());
            var issued = service.store().issue("demo", Role.READ_ONLY, Set.of(1), "", "/app");
            Settings settings;
            try (var reserved = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
                settings = new Settings("127.0.0.1", reserved.getLocalPort(), true, "");
                assertThrows(Exception.class, () -> service.start(settings, new char[0]));
                assertFalse(service.store().settings().autoStart());
                assertFalse(service.startupError().isBlank());
                assertFalse(service.running());
            }
            service.start(settings, new char[0]);
            assertTrue(service.startupError().isBlank());
            assertTrue(service.running());
            String config = service.config(issued.client(), issued.token());
            assertTrue(config.contains(settings.endpoint()));
            String request = """
                    {"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"list_servers","arguments":{}}}
                    """;
            HttpRequest call = HttpRequest.newBuilder(URI.create(settings.endpoint()))
                    .timeout(Duration.ofSeconds(5))
                    .header("Accept", "application/json, text/event-stream")
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + issued.token())
                    .POST(HttpRequest.BodyPublishers.ofString(request)).build();
            try (var http = HttpClient.newHttpClient()) {
                var response = http.send(call, HttpResponse.BodyHandlers.ofString());
                assertEquals(200, response.statusCode());
                String text = EasyMcpJson.mapper().readTree(response.body()).at("/result/content/0/text").asText();
                assertTrue(text.contains("visible-app"), text);
                assertFalse(text.contains("restricted-app"));
                assertFalse(text.contains("private-password"));
                assertFalse(service.store().history().isEmpty());
                service.stop();
                assertFalse(service.running());
                assertThrows(java.io.IOException.class, () -> http.send(call, HttpResponse.BodyHandlers.ofString()));
                service.autoStart();
                assertTrue(service.running(), service.startupError());
                assertEquals(200, http.send(call, HttpResponse.BodyHandlers.ofString()).statusCode());
                var updated = service.store().update(issued.client(), "demo", Role.READ_ONLY, Set.of(2), "",
                        "/app", Set.of("list_servers"), Set.of(), Set.of());
                var changed = http.send(call, HttpResponse.BodyHandlers.ofString()).body();
                assertTrue(changed.contains("restricted-app") && !changed.contains("visible-app"));
                service.store().update(updated, "demo", Role.READ_ONLY, Set.of(2), "", "/app", Set.of(), Set.of(), Set.of());
                assertTrue(http.send(call, HttpResponse.BodyHandlers.ofString()).body().contains("Unknown or unavailable tool"));
                service.store().revoke(issued.client().id());
                assertEquals(401, http.send(call, HttpResponse.BodyHandlers.ofString()).statusCode());
            }
        } finally {
            service.shutdown();
        }
    }

    private static HostServerConfig host(int id, String name) {
        var host = new HostServerConfig();
        host.setId(id);
        host.setEnv("Staging");
        host.setDisplayName(name);
        host.setIp("192.0.2." + id);
        host.setPort("22");
        host.setUsername("tester");
        host.setPassword("private-password");
        return host;
    }
}
