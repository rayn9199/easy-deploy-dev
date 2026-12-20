package com.easy.deploy.mcp.network;

import com.easy.deploy.mcp.network.McpApi.*;
import org.eclipse.jgit.api.Git;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.tools.ToolProvider;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RepositoryToolsTest {
    @TempDir Path data;
    private Git git;
    private Path root;
    private NetworkGateway gateway;
    private RepositoryTools tools;
    private Client client;
    private final Approver approver = mock(Approver.class);
    private final List<String> configured = new ArrayList<>();
    private String id;

    @BeforeEach void setup() throws Exception {
        root = Files.createDirectory(data.resolve("demo")).toRealPath();
        git = Git.init().setDirectory(root.toFile()).call();
        configured.add(root.toString());
        configured.add(data.resolve("unauthorized").toString());
        client = new Client("a", "Dev", Role.DEVELOPER, Set.of(), "", "",
                WorkflowCatalog.permissions(Role.DEVELOPER), Set.of(root.toString()), Set.of());
        Access access = mock(Access.class);
        when(access.active(client)).thenReturn(true);
        gateway = new NetworkGateway(access, approver, false, data, null, null, null, null, null);
        tools = new RepositoryTools(gateway, () -> configured);
        var result = (Map<?, ?>) tools.call(client, "list_repositories", Map.of());
        assertEquals(1, result.get("total"));
        assertFalse(result.toString().contains(data.toString()));
        id = (String) ((Map<?, ?>) ((List<?>) result.get("repositories")).getFirst()).get("id");
    }

    @AfterEach void close() {
        git.close();
        gateway.close();
    }

    private String commit(String name, String text) throws Exception {
        Path path = root.resolve(name);
        Files.createDirectories(path.getParent());
        Files.writeString(path, text);
        git.add().addFilepattern(name).call();
        return git.commit().setMessage("Change settings\n\nprivate text").setAuthor("Author", "private@test.invalid")
                .setCommitter("Author", "private@test.invalid").call().name();
    }

    @Test void pinnedRevisionNeverReadsTheWorkTreeOrDisclosesMessageBodies() throws Exception {
        String path = "src/main/resources/conf/server.xml";
        String first = commit(path, "original");
        String second = commit(path, "updated");
        Files.writeString(root.resolve(path), "dirty");
        var log = tools.call(client, "list_commits", Map.of("repository", id, "limit", 1)).toString();
        assertTrue(log.contains(second) && log.contains("Change settings") && log.contains("Author"));
        assertFalse(log.contains(first) || log.contains("private"));
        var changed = tools.call(client, "get_commit_changes", Map.of("repository", id, "commit", second)).toString();
        assertTrue(changed.contains("MODIFY") && changed.contains(path));
        var files = tools.artifacts(client, id, first);
        assertEquals(Set.of("conf/server.xml"), files.keySet());
        try (var snapshot = gateway.files.snapshot(client, List.of(), List.copyOf(files.values()), false)) {
            assertEquals("original", Files.readString(Path.of(snapshot.paths().getFirst())));
        }
        gateway.files.discard(client, files.values());
        assertThrows(IllegalArgumentException.class, () ->
                gateway.files.snapshot(client, List.of(), List.copyOf(files.values()), false));
        verifyNoInteractions(approver);
    }

    @Test void scopeRevisionAndPathChecksPrecedeCompilerAndUpload() throws Exception {
        String invalid = commit("secrets/config.xml", "sensitive");
        assertThrows(IllegalArgumentException.class, () -> tools.artifacts(client, id, invalid));
        for (String revision : List.of("HEAD", "HEAD:foo", "e".repeat(40))) {
            assertThrows(IllegalArgumentException.class, () -> tools.artifacts(client, id, revision));
        }
        for (String path : List.of("../Break.java", "/Break.java", "Break.java", ".git/Break.java")) {
            assertThrows(IllegalArgumentException.class, () -> tools.call(client, "compile_files",
                    Map.of("repository", id, "files", List.of(path))));
        }
        assertThrows(SecurityException.class, () -> tools.artifacts(client, root.toString(), invalid));
        configured.clear();
        assertThrows(SecurityException.class, () -> tools.artifacts(client, id, invalid));
        verifyNoInteractions(approver);
    }

    @Test void compilerUsesPinnedSourcesAndLocalDependenciesOnlyAfterApproval() throws Exception {
        String name = "src/main/java/pkg/Main.java";
        String sha = commit(name, "package pkg; public class Main extends Base { static class Inner {} }");
        Files.writeString(root.resolve(name), "broken working copy");
        var args = Map.<String, Object>of("repository", id, "files", List.of(name));
        assertThrows(SecurityException.class, () -> tools.call(client, "compile_files", args));
        Path classes = Files.createDirectories(root.resolve("target/classes"));
        Path base = Files.writeString(data.resolve("Base.java"), "package pkg; public class Base {}");
        assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, null, null,
                "-proc:none", "-d", classes.toString(), base.toString()));
        when(approver.approve(argThat(a -> a.operation().equals("compile_files")
                && a.target().contains(sha) && a.details().contains(name)))).thenReturn(true);
        var result = (Map<?, ?>) tools.call(client, "compile_files", args);
        assertEquals(sha, result.get("commit"));
        var artifacts = (Map<?, ?>) result.get("artifacts");
        assertEquals(Set.of("pkg/Main.class", "pkg/Main$Inner.class"), artifacts.keySet());
        assertFalse(Files.exists(classes.resolve("pkg/Main.class")));
        try (var staged = gateway.files.snapshot(client, List.of(), List.of((String) artifacts.get("pkg/Main.class")), false)) {
            var bytes = Files.readAllBytes(Path.of(staged.paths().getFirst()));
            assertEquals(0xcafebabe, java.nio.ByteBuffer.wrap(bytes).getInt());
        }
    }
}
