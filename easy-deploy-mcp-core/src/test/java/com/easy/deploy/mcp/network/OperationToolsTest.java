package com.easy.deploy.mcp.network;

import com.easy.deploy.core.deploy.bean.EasyBackupFile;
import com.easy.deploy.core.deploy.bean.EasyBackupTask;
import com.easy.deploy.core.deploy.channel.RemoteOperations;
import com.easy.deploy.core.deploy.channel.RemoteSession;
import com.easy.deploy.core.deploy.channel.RemoteSessionFactory;
import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.easy.deploy.core.ssh.EasySshExecResult;
import com.easy.deploy.mcp.network.McpApi.*;
import com.easy.deploy.mcp.security.EasyMcpSecurityGuard;
import com.easy.deploy.mcp.security.EasyMcpSecurityProperties;
import com.easy.deploy.mcp.service.EasyMcpHostService;
import com.easy.deploy.mcp.tool.EasyBackupTool;
import com.easy.deploy.mcp.tool.EasyRemoteReadTool;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class OperationToolsTest {
    @TempDir Path data;
    private final Access access = mock(Access.class);
    private final Approver approver = mock(Approver.class);
    private final RemoteSessionFactory sessions = mock(RemoteSessionFactory.class);
    private final RemoteSession session = mock(RemoteSession.class);
    private final RemoteOperations ops = mock(RemoteOperations.class);
    private final EasyBackupTool backups = mock(EasyBackupTool.class);
    private final HostServerConfig host = new HostServerConfig();
    private final Client client = new Client("id", "Test", Role.OPERATOR, Set.of(1), "", "/app",
            WorkflowCatalog.permissions(Role.OPERATOR), Set.of(), Set.of("test"));
    private NetworkGateway gateway;

    @BeforeEach void setup() {
        host.setId(1);
        host.setEnv("test");
        host.setIp("example");
        host.setPort("22");
        host.setUsername("deploy");
        host.setBaseDir("/app");
        host.setBackupDir("/app/backup");
        var hosts = mock(EasyMcpHostService.class);
        var reads = mock(EasyRemoteReadTool.class);
        when(hosts.findAll()).thenReturn(List.of(host));
        when(access.active(client)).thenReturn(true);
        when(reads.sessions()).thenReturn(sessions);
        when(sessions.open(host)).thenReturn(session);
        when(session.newChannel()).thenReturn(ops);
        gateway = new NetworkGateway(access, approver, false, data, hosts, reads, null, backups,
                new EasyMcpSecurityGuard(new EasyMcpSecurityProperties()));
    }

    @AfterEach void close() { gateway.close(); }

    private static EasySshExecResult output(String text) {
        return new EasySshExecResult(0, text, "sensitive diagnostic");
    }

    @Test void verifiesEnvironmentAndChecksBothChannelTypes() throws Exception {
        assertTrue(gateway.call(client, "check_connection", Map.of("host", 1)).toString().contains("connected=true"));
        verify(ops).close();
        when(session.exec(contains("/proc/uptime"), anyLong())).thenReturn(output("60\n0.5\n80\n40\n91\n23\n24\n"));
        var result = (Map<?, ?>) gateway.call(client, "get_server_status", Map.of("host", 1));
        assertEquals(24, result.get("cpuPercent"));
        assertFalse(result.toString().contains("sensitive"));
        host.setChannelType("agent");
        when(sessions.testAgentChannel(host)).thenReturn("sensitive diagnostic");
        result = (Map<?, ?>) gateway.call(client, "check_connection", Map.of("host", 1));
        assertEquals(false, result.get("connected"));
        assertFalse(result.toString().contains("sensitive"));
        host.setEnv("production");
        assertThrows(SecurityException.class, () -> gateway.call(client, "check_connection", Map.of("host", 1)));
    }

    @Test void searchVerifiesPathAndMatchesKeywordLiterallyInTheTimeWindow() throws Exception {
        String log = "2026-04-10 12:00:00 $(id)\n2026-04-10T12:01:00 $(id)\n2026-04-10 12:02:00 $(id)\n";
        when(ops.verifyPath("/app/server log", false)).thenReturn(true);
        when(session.exec(eq("tail -c 1048577 '/app/server log'"), anyLong())).thenReturn(output(log));
        var result = (Map<?, ?>) gateway.call(client, "search_logs", Map.of("host", 1, "path", "/app/server log",
                "keyword", "$(id)", "lines", 2, "from", "2026-04-10 12:00:00", "to", "2026-04-10T12:01:00"));
        assertEquals(List.of("2026-04-10T12:01:00 $(id)"), result.get("matches"));
        assertThrows(SecurityException.class, () -> gateway.call(client, "search_logs",
                Map.of("host", 1, "path", "/app/backup/log", "keyword", "x")));
        verify(session, never()).exec(contains("$(id)"), anyLong());
    }

    @Test void healthUsesOnlyTheDesktopEndpointAndNeverFollowsRedirects() throws Exception {
        HttpServer http = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        AtomicInteger redirected = new AtomicInteger();
        http.createContext("/check", exchange -> {
            exchange.getResponseHeaders().set("Location", "/secret");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });
        http.createContext("/secret", exchange -> {
            redirected.incrementAndGet();
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        http.start();
        try {
            String url = "http://127.0.0.1:" + http.getAddress().getPort() + "/check";
            when(access.profiles()).thenReturn(List.of(new Profile("web", 1, "/app", url, "", "")));
            var result = (Map<?, ?>) gateway.call(client, "health_check", Map.of("template", "web"));
            assertEquals(302, result.get("statusCode"));
            assertFalse(result.toString().contains(url));
            assertEquals(0, redirected.get());
            result = (Map<?, ?>) gateway.call(client, "health_check", Map.of("template", "web", "url", url));
            assertEquals(false, result.get("success"));
        } finally {
            http.stop(0);
        }
    }

    @Test void restartBindsApprovalToExactDesktopService() throws Exception {
        Profile web = new Profile("web", 1, "/app", "", "example", "");
        when(access.profiles()).thenReturn(List.of(web));
        var args = Map.<String, Object>of("template", "web");
        assertThrows(SecurityException.class, () -> gateway.operations.call(client, "restart_service", args));
        verify(approver).approve(argThat(a -> a.details().contains("example.service")));
        when(approver.approve(any())).thenAnswer(invocation -> {
            when(access.profiles()).thenReturn(List.of(new Profile("web", 1, "/app", "", "other", "")));
            return true;
        }).thenReturn(true);
        assertThrows(SecurityException.class, () -> gateway.operations.call(client, "restart_service", args));
        verifyNoInteractions(session);
        when(access.profiles()).thenReturn(List.of(web));
        when(session.exec(endsWith("restart -- 'example.service'"), anyLong())).thenReturn(output(""));
        when(session.exec(endsWith("is-active -- 'example.service'"), anyLong())).thenReturn(output("active\n"));
        var result = (Map<?, ?>) gateway.operations.call(client, "restart_service", args);
        assertEquals(true, result.get("active"));
        verify(session).exec(endsWith("restart -- 'example.service'"), anyLong());
        result = (Map<?, ?>) gateway.call(client, "get_service_status", args);
        assertEquals("active", result.get("state"));
    }

    @Test void backupRequiresApprovalPreflightsAllSourcesAndRecordsOnlySuccessfulCopies() throws Exception {
        var args = Map.<String, Object>of("host", 1, "files", List.of("/app/a", "/app/b"));
        assertThrows(SecurityException.class, () -> gateway.operations.call(client, "create_backup", args));
        verifyNoInteractions(session, backups);
        when(approver.approve(any())).thenReturn(true);
        when(ops.verifyPath("/app/a", false)).thenReturn(true);
        var result = (Map<?, ?>) gateway.operations.call(client, "create_backup", args);
        assertEquals(false, result.get("success"));
        verifyNoInteractions(backups);
        when(ops.verifyPath("/app/b", false)).thenReturn(true);
        when(backups.createScopedTask(host)).thenReturn("7");
        when(session.exec(startsWith("cp -p '/app/a' '/app/backup/mcp/"), anyLong())).thenReturn(output(""));
        when(session.exec(startsWith("cp -p '/app/b' '/app/backup/mcp/"), anyLong()))
                .thenReturn(new EasySshExecResult(1, "", "sensitive"));
        result = (Map<?, ?>) gateway.operations.call(client, "create_backup", args);
        assertEquals(false, result.get("success"));
        assertEquals("7", result.get("backupTaskId"));
        assertEquals(1, result.get("fileCount"));
        verify(backups).recordScopedCopy(eq("7"), eq("/app/a"), endsWith("/a"));
        verify(backups, never()).recordScopedCopy(anyString(), eq("/app/b"), anyString());
        assertFalse(result.toString().contains("sensitive"));
    }

    @Test void compareRequiresVisibleLedgerAndHidesBackupPathsAndHashes() throws Exception {
        var task = new EasyBackupTask();
        task.setTaskId("5");
        task.setHostInfo(host);
        var file = new EasyBackupFile("/app/a", "/app/backup/a");
        var args = Map.<String, Object>of("backupTaskId", "5");
        task.setBackupFileList(List.of(file, new EasyBackupFile("/other", "/app/backup/b")));
        when(backups.tasks()).thenReturn(List.of(task));
        assertThrows(SecurityException.class, () -> gateway.call(client, "compare_backup", args));
        verifyNoInteractions(session);
        task.setBackupFileList(List.of(file));
        when(ops.verifyPath(anyString(), eq(false))).thenReturn(true);
        when(ops.exec(startsWith("sha256sum "), anyLong())).thenReturn(output("a".repeat(64)), output("b".repeat(64)));
        var result = (Map<?, ?>) gateway.call(client, "compare_backup", args);
        assertEquals(List.of(Map.of("sourcePath", "/app/a", "status", "modified")), result.get("files"));
        assertFalse(result.toString().contains("/app/backup"));
    }
}
