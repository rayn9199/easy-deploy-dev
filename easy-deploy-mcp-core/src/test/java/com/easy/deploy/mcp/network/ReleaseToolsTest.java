package com.easy.deploy.mcp.network;

import com.easy.deploy.core.deploy.channel.RemoteFileStat;
import com.easy.deploy.core.deploy.channel.RemoteOperations;
import com.easy.deploy.core.deploy.channel.RemoteSession;
import com.easy.deploy.core.deploy.channel.RemoteSessionFactory;
import com.easy.deploy.core.deploy.sync.EasySyncDeployResult;
import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.easy.deploy.core.ssh.EasySshExecResult;
import com.easy.deploy.mcp.network.McpApi.Access;
import com.easy.deploy.mcp.network.McpApi.Approver;
import com.easy.deploy.mcp.network.McpApi.Client;
import com.easy.deploy.mcp.network.McpApi.Profile;
import com.easy.deploy.mcp.network.McpApi.Role;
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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ReleaseToolsTest {
    @TempDir Path data;
    private final Access access = mock(Access.class);
    private final Approver approver = mock(Approver.class);
    private final EasyDeployTool deploy = mock(EasyDeployTool.class);
    private final RemoteSession session = mock(RemoteSession.class);
    private final RemoteOperations ops = mock(RemoteOperations.class);
    private final HostServerConfig first = host(1);
    private final HostServerConfig second = host(2);
    private final Client client = new Client("id", "dev", Role.DEVELOPER, Set.of(1, 2), "", "/app",
            WorkflowCatalog.permissions(Role.DEVELOPER), Set.of(), Set.of());
    private final Profile profile = new Profile("demo", 1, "/app/classes", "", "", "/opt/bin/retransform.sh");
    private NetworkGateway gateway;

    private static HostServerConfig host(int id) {
        var host = new HostServerConfig();
        host.setId(id);
        host.setIp("host-" + id);
        host.setPort("22");
        host.setUsername("deploy");
        host.setBackupDir("/app/backup");
        return host;
    }

    @BeforeEach void setup() {
        var hosts = mock(EasyMcpHostService.class);
        var reads = mock(EasyRemoteReadTool.class);
        var sessions = mock(RemoteSessionFactory.class);
        when(hosts.findAll()).thenReturn(List.of(first, second, host(3)));
        when(access.active(client)).thenReturn(true);
        when(access.profiles()).thenReturn(List.of(profile));
        when(reads.sessions()).thenReturn(sessions);
        when(sessions.open(any())).thenReturn(session);
        when(session.newChannel()).thenReturn(ops);
        when(deploy.deployScoped(any(), anyList(), anyString(), anyBoolean())).thenAnswer(call -> {
            var result = new EasySyncDeployResult();
            result.setSuccess(true);
            result.setDryRun(call.getArgument(3));
            result.setRemoteDir(call.getArgument(2));
            if (!result.isDryRun()) result.setBackupTaskId("22");
            return result;
        });
        gateway = new NetworkGateway(access, approver, false, data, hosts, reads, deploy,
                mock(EasyBackupTool.class), new EasyMcpSecurityGuard(new EasyMcpSecurityProperties()));
    }

    @AfterEach void close() { gateway.close(); }

    private String upload(String name, byte[] content) throws Exception {
        return gateway.upload(client, name, new ByteArrayInputStream(content)).get("fileId").toString();
    }

    private Map<?, ?> run(String operation, Map<String, Object> args) throws Exception {
        return (Map<?, ?>) gateway.releases.call(client, operation, args);
    }

    @Test void comparesEqualSizesByHashWithoutExecutingCommands() throws Exception {
        var ids = List.of(upload("a", new byte[]{1}), upload("b", new byte[]{1}), upload("c", new byte[]{1}));
        when(ops.verifyPath("/app/a", false)).thenReturn(true);
        when(ops.verifyPath("/app/b", false)).thenReturn(true);
        when(ops.stat(anyString())).thenReturn(RemoteFileStat.of(1, 0, false));
        when(ops.read("/app/a")).thenReturn(new ByteArrayInputStream(new byte[]{1}));
        when(ops.read("/app/b")).thenReturn(new ByteArrayInputStream(new byte[]{2}));
        var result = run("compare_files", Map.of("host", 1, "remoteDir", "/app", "fileIds", ids));
        assertEquals(List.of("unchanged", "changed", "missing"),
                ((List<?>) result.get("files")).stream().map(row -> ((Map<?, ?>) row).get("status")).toList());
        verify(ops, never()).read("/app/c");
        verify(session, never()).exec(anyString(), anyLong());
        verifyNoInteractions(deploy, approver);
    }

    @Test void validatesEntireBatchAndRequiresAllApprovalsBeforeAnyWrite() throws Exception {
        var ids = List.of(upload("a.jar", new byte[]{1, 2, 3}));
        assertThrows(SecurityException.class, () -> run("deploy_batch", Map.of(
                "hosts", List.of(1, 3), "remoteDir", "/app", "fileIds", ids, "dryRun", false)));
        assertThrows(SecurityException.class, () -> run("deploy_batch", Map.of(
                "hosts", List.of(1, 2), "remoteDir", "/app/backup", "fileIds", ids, "dryRun", false)));
        verifyNoInteractions(deploy, approver, session);
        var args = Map.<String, Object>of("hosts", List.of(1, 2), "remoteDir", "/app", "fileIds", ids, "dryRun", false);
        when(approver.approve(any())).thenReturn(true, false);
        assertThrows(SecurityException.class, () -> run("deploy_batch", args));
        verify(approver, times(2)).approve(argThat(a -> a.details().contains("ADD /app/a.jar (3 bytes) SHA-256 039058c6")));
        verifyNoInteractions(deploy);
        when(approver.approve(any())).thenReturn(true).thenAnswer(call -> {
            first.setIp("different");
            return true;
        });
        assertThrows(SecurityException.class, () -> run("deploy_batch", args));
        verifyNoInteractions(deploy);
    }

    @Test void batchDefaultsToPreviewAndRetainsBackupIdsOnPartialFailure() throws Exception {
        var ids = List.of(upload("a.jar", new byte[]{1, 2, 3}));
        var args = Map.<String, Object>of("hosts", List.of(1, 2), "remoteDir", "/app", "fileIds", ids);
        assertEquals(true, run("deploy_batch", args).get("dryRun"));
        verifyNoInteractions(approver, session);
        when(approver.approve(any())).thenReturn(true);
        when(deploy.deployScoped(eq(second), anyList(), eq("/app"), eq(false)))
                .thenThrow(new IllegalStateException("sensitive"));
        var result = run("deploy_batch", Map.of("hosts", List.of(1, 2), "remoteDir", "/app",
                "fileIds", ids, "dryRun", false));
        assertEquals(true, result.get("partial"));
        assertEquals(false, result.get("success"));
        assertTrue(result.toString().contains("backupTaskId=22"));
        assertFalse(result.toString().contains("sensitive"));
    }

    @Test void templateAndRemoteChangesInvalidateApproval() throws Exception {
        var args = Map.<String, Object>of("template", "demo", "fileIds", List.of(upload("app.jar", new byte[]{1})),
                "dryRun", false);
        when(approver.approve(any())).thenReturn(true);
        when(ops.verifyPath("/app/classes/app.jar", false)).thenReturn(false, true);
        assertThrows(SecurityException.class, () -> run("deploy_template", args));
        when(approver.approve(any())).thenAnswer(call -> {
            when(access.profiles()).thenReturn(List.of(new Profile("demo", 1, "/app/different", "", "", "")));
            return true;
        });
        assertThrows(SecurityException.class, () -> run("deploy_template", args));
        verifyNoInteractions(deploy);
    }

    @Test void hotReloadOnlyRunsForVerifiedClassesAndTrustedScripts() throws Exception {
        byte[] bytes = {(byte) 0xca, (byte) 0xfe, (byte) 0xba, (byte) 0xbe, 1};
        var args = Map.<String, Object>of("template", "demo", "fileIds", List.of(upload("App$Impl.class", bytes)),
                "dryRun", false);
        var invalid = Map.<String, Object>of("template", "demo", "fileIds", List.of(upload("App.class", new byte[]{1})));
        assertThrows(IllegalArgumentException.class, () -> run("hot_reload", invalid));
        when(access.profiles()).thenReturn(List.of(new Profile("demo", 1, "/app/classes", "", "",
                "/app/scripts/retransform.sh")));
        assertThrows(SecurityException.class, () -> run("hot_reload", args));
        verifyNoInteractions(deploy, approver);
        when(access.profiles()).thenReturn(List.of(profile));
        when(approver.approve(any())).thenReturn(true);
        when(ops.verifyPath(anyString(), eq(false))).thenReturn(true);
        when(ops.stat(anyString())).thenReturn(RemoteFileStat.of(bytes.length, 0, false));
        when(ops.read("/app/classes/App$Impl.class")).thenReturn(new ByteArrayInputStream(new byte[5]),
                new ByteArrayInputStream(bytes));
        assertEquals(true, run("hot_reload", args).get("partial"));
        verify(session, never()).exec(anyString(), anyLong());
        when(session.exec(anyString(), anyLong())).thenReturn(new EasySshExecResult(0, "", ""));
        assertEquals(true, run("hot_reload", args).get("success"));
        verify(session).exec("'/opt/bin/retransform.sh' '/app/classes/App$Impl.class'", 30_000);
    }

    @Test void commitArtifactsCanShareABasenameWithoutColliding() throws Exception {
        var ids = List.of(upload("Demo.class", new byte[]{1}), upload("Demo.class", new byte[]{2}));
        assertThrows(IllegalArgumentException.class, () -> gateway.files.snapshot(client, List.of(), ids, false));
        List<String> paths;
        try (var snapshot = gateway.files.snapshotArtifacts(client, ids)) {
            paths = snapshot.paths();
            assertArrayEquals(new byte[]{1}, Files.readAllBytes(Path.of(paths.getFirst())));
            assertArrayEquals(new byte[]{2}, Files.readAllBytes(Path.of(paths.getLast())));
            snapshot.verify();
        }
        for (var path : paths) assertFalse(Files.exists(Path.of(path)));
    }

    @Test void commitDeploymentSkipsUnchangedArtifactsAndPreservesDestinationPaths() throws Exception {
        var root = Files.createDirectory(data.resolve("project")).toRealPath();
        var c = new Client("repo", "developer", Role.DEVELOPER, Set.of(1), "", "/app",
                WorkflowCatalog.permissions(Role.DEVELOPER), Set.of(root.toString()), Set.of());
        when(access.active(c)).thenReturn(true);
        var repositories = new RepositoryTools(gateway, () -> List.of(root.toString()));
        var release = new ReleaseTools(gateway, repositories);
        try (var git = org.eclipse.jgit.api.Git.init().setDirectory(root.toFile()).call()) {
            var dir = Files.createDirectories(root.resolve("src/main/resources/conf"));
            Files.writeString(dir.resolve("a.xml"), "a");
            Files.writeString(dir.resolve("b.xml"), "b");
            git.add().addFilepattern(".").call();
            var commit = git.commit().setMessage("test").setAuthor("A", "a@example.org")
                    .setCommitter("A", "a@example.org").call().name();
            var catalog = (Map<?, ?>) repositories.call(c, "list_repositories", Map.of());
            var repo = ((Map<?, ?>) ((List<?>) catalog.get("repositories")).getFirst()).get("id");
            when(ops.verifyPath("/app/conf/a.xml", false)).thenReturn(true);
            when(ops.stat(anyString())).thenReturn(RemoteFileStat.of(1, 0, false));
            when(ops.read("/app/conf/a.xml")).thenAnswer(i -> new ByteArrayInputStream(new byte[]{97}));
            when(approver.approve(any())).thenReturn(true);
            var args = Map.<String, Object>of("host", 1, "repository", repo, "commit", commit,
                    "remoteDir", "/app", "dryRun", false);
            var result = (Map<?, ?>) release.call(c, "deploy_changes", args);
            assertEquals(1, result.get("skipped"));
            verify(approver).approve(argThat(a -> a.details().contains(commit)
                    && a.details().contains("ADD /app/conf/b.xml") && !a.details().contains("a.xml")));
            verify(deploy).deployScoped(eq(first), argThat(paths -> paths.size() == 1
                    && paths.getFirst().endsWith("b.xml")), eq("/app/conf"), eq(false));
            when(ops.verifyPath("/app/conf/b.xml", false)).thenReturn(true);
            when(ops.read("/app/conf/b.xml")).thenReturn(new ByteArrayInputStream(new byte[]{98}));
            var second = (Map<?, ?>) release.call(c, "deploy_changes", args);
            assertEquals(2, second.get("skipped"));
            verifyNoMoreInteractions(deploy, approver);
        }
    }
}
