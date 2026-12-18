package com.easy.deploy.mcp.network;

import com.easy.deploy.mcp.network.McpApi.Client;
import com.easy.deploy.mcp.network.McpApi.Role;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class McpFilesTest {
    @TempDir Path dir;

    private Client client(String id) {
        return new Client(id, id, Role.DEVELOPER, Set.of(1), dir.toString(), "/srv");
    }

    private McpFiles files() {
        return new McpFiles(dir.resolve("data"));
    }

    private InputStream content() {
        return new ByteArrayInputStream(new byte[]{97, 98, 99});
    }

    @Test
    void uploadsStayPrivateAndExpireWithoutChangingApprovalCopy() throws IOException {
        Clock clock = mock(Clock.class);
        try (var files = new McpFiles(dir.resolve("data"), clock)) {
            var receipt = files.upload(client("a"), "service.jar", content());
            assertEquals(3L, receipt.get("size"));
            assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", receipt.get("sha256"));
            assertFalse(receipt.toString().contains(dir.toString()));
            var ids = List.of(receipt.get("fileId").toString());
            assertThrows(IllegalArgumentException.class, () -> files.snapshot(client("b"), null, ids, false));
            assertThrows(IllegalArgumentException.class, () -> files.snapshot(client("a"), List.of("a"), ids, true));
            Path staged;
            try (var approval = files.snapshot(client("a"), null, ids, false)) {
                staged = Path.of(approval.paths().getFirst());
                assertEquals("service.jar", staged.getFileName().toString());
                assertTrue(approval.summary().contains(receipt.get("sha256").toString()));
                assertFalse(approval.summary().contains(dir.toString()));
                when(clock.millis()).thenReturn(Duration.ofMinutes(30).toMillis());
                assertThrows(IllegalArgumentException.class, () -> files.snapshot(client("a"), null, ids, false));
                approval.verify();
                assertEquals("abc", Files.readString(staged));
            }
            assertFalse(Files.exists(staged));
        }
        try (var children = Files.list(dir.resolve("data"))) {
            assertEquals(0, children.count());
        }
    }

    @Test
    void localCopyIsFrozenAndCheckedAfterApproval() throws IOException {
        Path source = Files.writeString(dir.resolve("发布.jar"), "initial");
        try (var files = files(); var snapshot = files.snapshot(client("a"), List.of(source.toString()), null, true)) {
            Files.writeString(source, "changed");
            Path staged = Path.of(snapshot.paths().getFirst());
            assertEquals("initial", Files.readString(staged));
            snapshot.verify();
            Files.delete(staged);
            Files.writeString(staged, "changed");
            assertThrows(IllegalArgumentException.class, snapshot::verify);
        }
    }

    @Test
    void rejectsSensitiveNamesAndReadOnlyClients() {
        try (var files = files()) {
            for (String name : List.of("../app", "a\\b", "a/b", "a\nb", "a:b", "x;id", ".env", "id_rsa",
                    "a.pem", "cert.P12", "private.key", "credentials.json", "desktop-mcp.db")) {
                assertThrows(IllegalArgumentException.class, () -> files.upload(client("a"), name, content()), name);
            }
            var reader = new Client("r", "r", Role.READ_ONLY, Set.of(1), dir.toString(), "/srv");
            assertThrows(IllegalArgumentException.class, () -> files.upload(reader, "app.jar", content()));
        }
    }

    @Test
    void blocksLocalReadsOutsideScopeAndOverLan() throws IOException {
        Path root = Files.createDirectory(dir.resolve("artifacts"));
        Path source = Files.writeString(root.resolve("a.jar"), "data");
        Path outside = Files.writeString(dir.resolve("other.jar"), "private");
        var client = new Client("a", "a", Role.OPERATOR, Set.of(1), root.toString(), "/srv");
        try (var files = files()) {
            var paths = List.of(source.toString());
            assertThrows(IllegalArgumentException.class, () -> files.snapshot(client, paths, null, false));
            for (Path path : List.of(outside, root.resolve("../other.jar"), root, Path.of("a.jar"),
                    root.resolve("missing.txt"), Files.writeString(root.resolve("key.pem"), "secret"))) {
                var error = assertThrows(IllegalArgumentException.class,
                        () -> files.snapshot(client, List.of(path.toString()), null, true));
                assertFalse(error.getMessage().contains(dir.toString()));
            }
            assertThrows(IllegalArgumentException.class, () ->
                    files.snapshot(client, List.of(source.toString(), source.toString()), null, true));
            if (dir.getFileSystem().supportedFileAttributeViews().contains("unix")) {
                for (Path linked : List.of(Files.createSymbolicLink(root.resolve("link"), outside),
                        Files.createSymbolicLink(root.resolve("sub"), dir).resolve("other.jar"),
                        Files.createLink(root.resolve("hard"), outside))) {
                    assertThrows(IllegalArgumentException.class, () -> files.snapshot(client, List.of(linked.toString()), null, true));
                }
            }
        }
    }

    @Test
    void streamAndClientLimitsAreEnforced() {
        try (var files = files()) {
            InputStream oversized = new InputStream() {
                @Override public int read() { return 1; }
                @Override public int read(byte[] b) { return b.length; }
            };
            assertThrows(IllegalArgumentException.class, () -> files.upload(client("a"), "app", oversized));
            for (int i = 0; i < 32; i++) files.upload(client("a"), "app", content());
            assertThrows(IllegalArgumentException.class, () -> files.upload(client("a"), "app", content()));
            files.upload(client("b"), "app", content());
        }
    }
}
