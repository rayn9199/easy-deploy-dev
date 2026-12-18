package com.easy.deploy.mcp.network;

import com.easy.deploy.core.deploy.bean.EasyBackupFile;
import com.easy.deploy.core.deploy.bean.EasyBackupTask;
import com.easy.deploy.core.deploy.manager.backup.EasyBackupManager;
import com.easy.deploy.core.deploy.sync.EasySyncDeployResult;
import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.easy.deploy.mcp.network.McpApi.*;
import com.easy.deploy.mcp.security.EasyMcpSecurityGuard;
import com.easy.deploy.mcp.security.EasyMcpSecurityProperties;
import com.easy.deploy.mcp.service.EasyMcpHostService;
import com.easy.deploy.mcp.tool.EasyBackupTool;
import com.easy.deploy.mcp.tool.EasyDeployTool;
import com.easy.deploy.mcp.tool.EasyRemoteReadTool;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class NetworkGatewayTest {
    @TempDir Path data;
    private final Access access = mock(Access.class);
    private final Approver approver = mock(Approver.class);
    private final EasyMcpHostService hosts = mock(EasyMcpHostService.class);
    private final EasyRemoteReadTool reads = mock(EasyRemoteReadTool.class);
    private final EasyDeployTool deploys = mock(EasyDeployTool.class);
    private final EasyBackupTool backups = mock(EasyBackupTool.class);
    private final HostServerConfig server = host(1, "demo");
    private final Client reader = client(Role.READ_ONLY);
    private final Client developer = client(Role.DEVELOPER);
    private final Client operator = client(Role.OPERATOR);
    private NetworkGateway gateway;

    private static Client client(Role role) {
        return new Client(role.name(), "Test", role, Set.of(1), "/local", "/app");
    }

    private static HostServerConfig host(int id, String name) {
        var host = new HostServerConfig();
        host.setId(id);
        host.setIp(name);
        host.setDisplayName(name);
        host.setPort("22");
        host.setUsername("deploy");
        host.setPassword("secret");
        host.setBackupDir("/app/backup");
        return host;
    }

    @BeforeEach void setup() {
        when(access.active(any())).thenReturn(true);
        when(hosts.findAll()).thenReturn(List.of(server, host(2, "private")));
        gateway = new NetworkGateway(access, approver, false, data, hosts, reads, deploys, backups,
                new EasyMcpSecurityGuard(new EasyMcpSecurityProperties()));
    }

    @AfterEach void close() { gateway.close(); }

    @Test void discoveryAndDirectCallsHaveSameScope() throws Exception {
        assertEquals(List.of("list_servers", "list_remote_dir", "read_remote_file", "tail_log", "list_backups"),
                gateway.tools(reader).stream().map(t -> t.get("name")).toList());
        assertFalse(gateway.tools(developer).toString().contains("localFiles"));
        assertThrows(SecurityException.class, () -> gateway.upload(reader, "a.txt", null));
        assertThrows(SecurityException.class, () -> gateway.call(reader, "deploy_files", Map.of()));
        assertThrows(SecurityException.class, () -> gateway.call(developer, "rollback", Map.of()));
        assertThrows(SecurityException.class, () -> gateway.call(operator, "exec", Map.of()));
        assertFalse(success(gateway.call(developer, "deploy_files",
                Map.of("host", 1, "remoteDir", "/app", "localFiles", List.of("/local/a.txt")))));
        var empty = new Client("empty", "Test", Role.OPERATOR, Set.of(), "", "/app");
        assertEquals(1, gateway.tools(empty).size());
        assertEquals(0, ((Map<?, ?>) gateway.call(empty, "list_servers", Map.of())).get("total"));
        verifyNoInteractions(approver, deploys, backups);
    }

    @Test void checksHostsAndLiteralPathsBeforeRead() throws Exception {
        String result = gateway.call(reader, "list_servers", Map.of()).toString();
        assertTrue(result.contains("demo"));
        assertFalse(result.contains("secret") || result.contains("private"));
        for (Object key : List.of(2, "private", 99)) {
            assertThrows(SecurityException.class, () -> gateway.call(reader, "tail_log",
                    Map.of("host", key, "path", "/app/log")));
        }
        for (String path : List.of("/application", "/app/../x", "/app/*", "/app//x",
                "/app/backup/data", "/app/x\ny", "/app/./backup")) {
            assertThrows(SecurityException.class, () -> gateway.call(reader, "read_remote_file",
                    Map.of("host", 1, "path", path)));
        }
        verifyNoInteractions(reads);
        when(reads.readRemoteFile(server, "/app/log", 32, true)).thenReturn(Map.of("success", true));
        assertTrue(success(gateway.call(reader, "read_remote_file",
                Map.of("host", "demo", "path", "/app/log", "maxBytes", 32))));
    }

    private static boolean success(Object result) {
        return Boolean.TRUE.equals(((Map<?, ?>) result).get("success"));
    }

    private Map<String, Object> deployment() throws Exception {
        var upload = gateway.upload(developer, "release.jar", new ByteArrayInputStream(new byte[]{1,2,3}));
        return new java.util.HashMap<>(Map.of("host", 1, "fileIds", List.of(upload.get("fileId")), "remoteDir", "/app"));
    }

    @Test void deploymentDefaultsToPreviewAndRequiresExplicitApproval() throws Exception {
        var args = deployment();
        var preview = new EasySyncDeployResult();
        preview.setDryRun(true);
        when(deploys.deployScoped(eq(server), anyList(), eq("/app"), eq(true))).thenReturn(preview);
        assertEquals(true, ((Map<?, ?>) gateway.call(developer, "deploy_files", args)).get("dryRun"));
        verifyNoInteractions(approver);
        args.put("dryRun", false);
        args.put("approved", true);
        assertFalse(success(gateway.call(developer, "deploy_files", args)));
        args.remove("approved");
        assertThrows(SecurityException.class, () -> gateway.call(developer, "deploy_files", args));
        verify(approver).approve(argThat(a -> a.details().contains("/app") && a.details().contains("release.jar")
                && a.details().contains("SHA-256 039058c6")));
        verify(deploys, never()).deployScoped(any(), anyList(), anyString(), eq(false));
        when(approver.approve(any())).thenReturn(true);
        var result = new EasySyncDeployResult();
        result.setSuccess(true);
        when(deploys.deployScoped(eq(server), anyList(), eq("/app"), eq(false))).thenReturn(result);
        assertTrue(success(gateway.call(developer, "deploy_files", args)));
    }

    @Test void revocationOrHostChangeDuringApprovalPreventsWrite() throws Exception {
        var args = deployment();
        args.put("dryRun", false);
        when(approver.approve(any())).thenAnswer(invocation -> {
            when(hosts.findAll()).thenReturn(List.of(host(1, "changed")));
            return true;
        }).thenAnswer(invocation -> {
            when(access.active(developer)).thenReturn(false);
            return true;
        });
        assertThrows(SecurityException.class, () -> gateway.call(developer, "deploy_files", args));
        assertThrows(SecurityException.class, () -> gateway.call(developer, "deploy_files", args));
        verifyNoInteractions(deploys);
    }

    private EasyBackupTask task(String id, EasyBackupFile... entries) {
        var task = new EasyBackupTask();
        task.setHostInfo(host(0, "demo"));
        task.setTaskId(id);
        task.setBackupFileList(List.of(entries));
        return task;
    }

    @Test void mixedTasksInvalidBackupPathsAndAmbiguousOwnersAreInvisible() throws Exception {
        var file = new EasyBackupFile("/app/a", "/app/backup/a");
        when(backups.tasks()).thenReturn(List.of(task("1", file, new EasyBackupFile("/other/b", "/app/backup/b")),
                task("2", new EasyBackupFile("/app/b", "/other/b"))));
        assertEquals(0, ((Map<?, ?>) gateway.call(reader, "list_backups", Map.of())).get("total"));
        assertThrows(SecurityException.class, () -> gateway.call(operator, "rollback", Map.of("backupTaskId", "1")));
        when(hosts.findAll()).thenReturn(List.of(server, host(2, "demo")));
        when(backups.tasks()).thenReturn(List.of(task("3", file)));
        assertThrows(SecurityException.class, () -> gateway.call(operator, "rollback", Map.of("backupTaskId", "3")));
        verifyNoInteractions(approver);
    }

    @Test void rollbackBindsApprovalToExactLedgerEntries() throws Exception {
        var file = new EasyBackupFile("/app/a", "/app/backup/a");
        file.setNew(true);
        when(backups.tasks()).thenReturn(List.of(task("7", file, new EasyBackupFile("/app/b", "/app/backup/b"))));
        var args = Map.<String, Object>of("backupTaskId", "7", "files", List.of("/app/a"));
        assertThrows(SecurityException.class, () -> gateway.call(operator, "rollback", args));
        verify(approver).approve(argThat(a -> a.details().contains("DELETE /app/a") && !a.details().contains("/app/b")));
        when(approver.approve(any())).thenAnswer(invocation -> {
            file.setNew(false);
            return true;
        });
        assertThrows(SecurityException.class, () -> gateway.call(operator, "rollback", args));
        verify(backups, never()).rollbackScoped(any(), anyList());
        when(backups.rollbackScoped(eq(server), anyList())).thenReturn(
                new EasyBackupManager.RestoreResult(true, "", List.of(), List.of("/app/a")));
        assertTrue(success(gateway.call(operator, "rollback", args)));
        verify(backups).rollbackScoped(eq(server), argThat(files -> files.size() == 1 && !files.getFirst().isNew()
                && "/app/a".equals(files.getFirst().getSourcePath())));
    }
}
