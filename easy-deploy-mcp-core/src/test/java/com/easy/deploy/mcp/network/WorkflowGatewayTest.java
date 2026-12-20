package com.easy.deploy.mcp.network;

import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.easy.deploy.mcp.network.McpApi.*;
import com.easy.deploy.mcp.security.EasyMcpSecurityGuard;
import com.easy.deploy.mcp.security.EasyMcpSecurityProperties;
import com.easy.deploy.mcp.service.EasyMcpHostService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class WorkflowGatewayTest {
    @TempDir Path home;

    @Test void everyRoleHasMatchingDiscoveryAndLegacyTokensKeepTheirOriginalTools() {
        for (Role role : Role.values()) {
            var permissions = WorkflowCatalog.permissions(role);
            var full = new Client("a", "test", role, Set.of(1), "", "/app",
                    permissions, Set.of(home.toString()), Set.of());
            var tools = NetworkTools.allowed(full, false);
            assertEquals(permissions, tools.stream().map(NetworkTools.Tool::name).collect(Collectors.toSet()));
            assertEquals(permissions.size(), tools.size());
            assertFalse(tools.toString().contains("localFiles"));
            var old = new Client("b", "old", role, Set.of(1), "", "/app");
            assertEquals(WorkflowCatalog.legacy(role), NetworkTools.allowed(old, true).stream()
                    .map(NetworkTools.Tool::name).collect(Collectors.toSet()));
        }
        assertEquals(30, WorkflowCatalog.permissions(Role.OPERATOR).size());
    }

    @Test void anEnvironmentChangeAlsoRemovesTemplateAccessAndDoesNotLeakConfiguration() throws Exception {
        var store = new McpStore(home);
        var host = new HostServerConfig();
        host.setId(1);
        host.setEnv("QA");
        host.setIp("192.0.2.1");
        var hosts = mock(EasyMcpHostService.class);
        when(hosts.findAll()).thenReturn(List.of(host));
        store.saveProfile(new Profile("one", 1, "/app/test", "https://internal.invalid", "unit", ""));
        store.saveProfile(new Profile("outside", 1, "/other", "", "", ""));
        var issued = store.issue("reader", Role.READ_ONLY, Set.of(1), "", "/app",
                Set.of("list_servers", "list_deploy_templates"), Set.of(), Set.of("QA"));
        var client = issued.client();
        try (var gateway = new NetworkGateway(store, a -> fail(), false, home, hosts,
                null, null, null, new EasyMcpSecurityGuard(new EasyMcpSecurityProperties()))) {
            var view = gateway.call(client, "list_deploy_templates", Map.of()).toString();
            assertTrue(view.contains("one"));
            assertFalse(view.contains("internal.invalid") || view.contains("outside") || view.contains("unit"));
            assertThrows(SecurityException.class, () -> gateway.call(client, "read_remote_file",
                    Map.of("host", 1, "path", "/app/test")));
            assertThrows(SecurityException.class, () -> gateway.upload(client, "a.txt", null));
            assertEquals(1, gateway.profiles(client).size());
            host.setEnv("Production");
            assertTrue(gateway.profiles(client).isEmpty());
            assertThrows(SecurityException.class, () -> gateway.host(client, 1));
            assertEquals(0, ((Map<?, ?>) gateway.call(client, "list_servers", Map.of())).get("total"));
        }
    }

    @Test void invalidOrIncompleteRequestsDoNotReachQueue() throws Exception {
        var store = new McpStore(home);
        var c = store.issue("operator", Role.OPERATOR, Set.of(1), "", "/app",
                Set.of("deploy_batch", "get_task_status", "restart_service"), Set.of(), Set.of()).client();
        try (var gateway = new NetworkGateway(store, a -> fail(), false, home, null,
                null, null, null, new EasyMcpSecurityGuard(new EasyMcpSecurityProperties()))) {
            for (Object ids : List.of(List.of(1, 1), List.of("1"), List.of(), List.of(0), List.of(2147483648L))) {
                var result = gateway.call(c, "deploy_batch", Map.of("hosts", ids, "fileIds", List.of("f"), "remoteDir", "/app"));
                assertEquals(false, ((Map<?, ?>) result).get("success"));
            }
            var result = gateway.call(c, "restart_service", Map.of("template", "demo", "command", "ignored"));
            assertEquals(false, ((Map<?, ?>) result).get("success"));
            assertTrue(gateway.tasks().all().isEmpty());
        }
    }
}
