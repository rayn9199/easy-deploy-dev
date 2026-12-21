package com.easy.deploy.mcp.network;

import com.easy.deploy.mcp.network.McpApi.Audit;
import com.easy.deploy.mcp.network.McpApi.Client;
import com.easy.deploy.mcp.network.McpApi.Issued;
import com.easy.deploy.mcp.network.McpApi.Profile;
import com.easy.deploy.mcp.network.McpApi.Role;
import com.easy.deploy.mcp.network.McpApi.Settings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class McpStoreTest {
    @TempDir
    Path directory;

    @Test
    void settingsPersistAndRequireSafeListenerConfiguration() throws Exception {
        Path storage = directory.resolve("storage with space # and %");
        McpStore store = new McpStore(storage);
        assertEquals(new Settings("127.0.0.1", 17890, false, ""), store.settings());

        Settings local = new Settings("127.0.0.1", 17234, true, "");
        store.save(local);
        assertEquals(local, new McpStore(storage).settings());
        assertThrows(IllegalArgumentException.class, () -> store.save(new Settings("0.0.0.0", 17234, false, "")));
        assertThrows(IllegalArgumentException.class, () -> store.save(new Settings("127.0.0.1", 0, false, "")));
        assertThrows(IllegalArgumentException.class, () -> store.save(new Settings("192.168.1.2", 17234, false, "")));

        Path keystore = Files.createFile(directory.resolve("listener.p12"));
        Settings lan = new Settings("172.16.1.2", 17234, false, keystore.toString());
        store.save(lan);
        assertEquals(lan, new McpStore(storage).settings());
        assertThrows(IllegalArgumentException.class, () -> store.save(new Settings(
                "172.16.1.2", 17234, true, keystore.toString())));
        assertThrows(IllegalArgumentException.class, () -> store.save(new Settings(
                "172.32.1.2", 17234, false, keystore.toString())));
        assertEquals(lan, store.settings());
    }

    @Test
    void credentialsAreIndependentAndRevocationPersists() throws Exception {
        McpStore first = new McpStore(directory);
        Issued developer = first.issue("Assistant", Role.DEVELOPER, Set.of(7, 13), directory.toString(), "/srv/app/");
        Issued observer = first.issue("Assistant", Role.READ_ONLY, Set.of(), "", "");
        assertNotEquals(developer.token(), observer.token());
        assertEquals("/srv/app", developer.client().remoteRoot());
        assertFalse(developer.toString().contains(developer.token()));
        assertEquals("", first.lastSeen(developer.client().id()));

        McpStore reopened = new McpStore(directory);
        assertEquals(Set.of(developer.client(), observer.client()), Set.copyOf(reopened.clients()));
        assertEquals(developer.client(), reopened.authenticate(developer.token()));
        assertFalse(first.lastSeen(developer.client().id()).isBlank());
        assertEquals(developer.client(), first.authenticate(developer.token()));
        assertNull(reopened.authenticate("invalid"));
        Client forged = new Client(developer.client().id(), "Assistant", Role.OPERATOR, Set.of(7, 13),
                directory.toRealPath().toString(), "/srv/app");
        assertFalse(reopened.active(forged));

        String database = new String(Files.readAllBytes(directory.resolve("desktop-mcp.db")), StandardCharsets.ISO_8859_1);
        assertFalse(database.contains(developer.token()));
        assertFalse(database.contains(observer.token()));
        first.revoke(developer.client().id());
        assertFalse(reopened.active(developer.client()));
        assertNull(reopened.authenticate(developer.token()));
        assertEquals(observer.client(), reopened.authenticate(observer.token()));
        assertEquals(List.of(observer.client()), reopened.clients());
    }

    @Test
    void migrationKeepsOldTokensAndOnlyTheOriginalTools() {
        McpStore original = new McpStore(directory);
        var tokens = List.of(
                original.issue("Read", Role.READ_ONLY, Set.of(7), "", "/srv"),
                original.issue("Dev", Role.DEVELOPER, Set.of(7), "", "/srv"),
                original.issue("Ops", Role.OPERATOR, Set.of(7), "", "/srv"));
        // Recreate the previous schema, retaining the exact salts and token hashes.
        original.withConnection(connection -> {
            try (var statement = connection.createStatement()) {
                statement.executeUpdate("ALTER TABLE clients DROP COLUMN grants");
                statement.executeUpdate("ALTER TABLE clients DROP COLUMN token_cipher");
            }
            return null;
        });

        McpStore migrated = new McpStore(directory);
        var expected = new HashSet<>(Set.of("list_servers", "list_remote_dir", "read_remote_file",
                "tail_log", "list_backups"));
        for (Issued token : tokens) {
            assertTrue(migrated.reveal(token.client()).isEmpty());
            assertNull(migrated.authenticate(token.token().substring(0, token.token().length()-1) + "!"));
            assertTrue(migrated.reveal(token.client()).isEmpty());
            Client client = migrated.authenticate(token.token());
            assertEquals(token, new McpStore(directory).reveal(client).orElseThrow());
            assertEquals(token.client(), client);
            assertEquals(new Client(client.id(), client.name(), client.role(), Set.of(7), "", "/srv"), client);
            if (client.role() == Role.DEVELOPER) expected.add("deploy_files");
            if (client.role() == Role.OPERATOR) expected.add("rollback");
            assertEquals(expected, client.permissions());
            assertTrue(client.repositories().isEmpty());
            assertTrue(client.environments().isEmpty());
        }
        assertEquals(3, new McpStore(directory).clients().size());
    }

    @Test
    void grantsAreExactImmutableAndBoundedByRole() {
        McpStore store = new McpStore(directory);
        var permissions = new HashSet<>(Set.of("search_logs", "list_servers"));
        var environments = new HashSet<>(Set.of("运营", "QA, east"));
        var issued = store.issue("Dev", Role.DEVELOPER, Set.of(7), "", "/srv",
                permissions, Set.of(), environments);
        permissions.add("deploy_files");
        environments.clear();
        var empty = store.issue("Empty", Role.OPERATOR, Set.of(7), "", "/srv",
                Set.of(), Set.of(), Set.of());

        McpStore reopened = new McpStore(directory);
        assertTrue(reopened.authenticate(empty.token()).permissions().isEmpty());
        Client client = reopened.authenticate(issued.token());
        assertEquals(issued.client(), client);
        assertEquals(Set.of("search_logs", "list_servers"), client.permissions());
        assertEquals(Set.of("运营", "QA, east"), client.environments());
        assertFalse(reopened.active(new Client(client.id(), client.name(), client.role(), client.hostIds(),
                "", "/srv", client.permissions(), Set.of(), Set.of())));
        assertThrows(IllegalArgumentException.class, () -> store.issue("Dev", Role.DEVELOPER, Set.of(7),
                "", "/srv", Set.of("restart_service"), Set.of(), Set.of()));
        assertThrows(IllegalArgumentException.class, () -> store.issue("Dev", Role.OPERATOR, Set.of(7),
                "", "/srv", Set.of("unknown_tool"), Set.of(), Set.of()));
        assertThrows(IllegalArgumentException.class, () -> store.issue("Dev", Role.READ_ONLY, Set.of(7),
                "", "/srv", Set.of("deploy_files"), Set.of(), Set.of()));
        assertThrows(IllegalArgumentException.class, () -> store.issue("Dev", Role.READ_ONLY, Set.of(7),
                "", "/srv", Set.of("list_servers"), Set.of(), Set.of(" ")));
    }

    @Test
    void repositoryGrantsAreLimitedToConfiguredRealPaths() throws Exception {
        Path checkout = Files.createDirectory(directory.resolve("repo, 1"));
        String canonical = checkout.toRealPath().toString();
        McpStore store = new McpStore(directory, () -> List.of(canonical));
        Issued issued = store.issue("Reader", Role.READ_ONLY, Set.of(), "", "",
                Set.of("list_commits"), Set.of(checkout.resolve(".").toString()), Set.of());
        assertThrows(IllegalArgumentException.class, () -> store.issue("Reader", Role.READ_ONLY, Set.of(),
                "", "", Set.of("list_commits"), Set.of(directory.toString()), Set.of()));
        Files.delete(checkout);
        assertEquals(Set.of(canonical), new McpStore(directory).authenticate(issued.token()).repositories());
    }

    @Test
    void profilesPersistAndRejectUnpinnedOrUnsafeTargets() {
        McpStore store = new McpStore(directory);
        var app = new Profile("Demo", 9, "/srv/app/", "https://app:8080/health",
                "app@blue.service", "/opt/ops/retransform.sh");
        assertEquals("/srv/app", app.remoteDir());
        store.saveProfile(app);
        McpStore reopened = new McpStore(directory);
        assertEquals(List.of(app), reopened.profiles());
        var updated = new Profile("Demo", 10, "", "", "app", "");
        reopened.saveProfile(updated);
        assertEquals(List.of(updated), store.profiles());
        store.deleteProfile("Demo");
        assertTrue(reopened.profiles().isEmpty());

        assertThrows(IllegalArgumentException.class, () -> new Profile("App", 0, "", "", "app", ""));
        assertThrows(IllegalArgumentException.class, () -> new Profile(" ", 1, "", "", "app", ""));
        for (String dir : List.of("/", "./app", "/srv/../etc", "/srv/*", "/app;cmd")) {
            assertThrows(IllegalArgumentException.class, () -> new Profile("App", 1, dir, "", "", ""));
        }
        for (String url : List.of("file:///etc/passwd", "http://user:pass@host/", "https://app/?token=abc",
                "https://app:70000/", "http://", "https://app/#fragment")) {
            assertThrows(IllegalArgumentException.class, () -> new Profile("App", 1, "", url, "", ""));
        }
        for (String service : List.of("--all", "app;stop", "app.service other", "*")) {
            assertThrows(IllegalArgumentException.class, () -> new Profile("App", 1, "", "", service, ""));
        }
        for (String path : List.of("/ops/run.sh", "/app/retransform.sh", "retransform.sh", "/../retransform.sh")) {
            assertThrows(IllegalArgumentException.class, () -> new Profile("App", 1, "/app", "", "", path));
        }
    }

    @Test
    void rootsAndHostScopesAreValidated() {
        McpStore store = new McpStore(directory);
        assertThrows(IllegalArgumentException.class, () -> store.issue("Client", Role.OPERATOR, Set.of(0), "", ""));
        assertThrows(IllegalArgumentException.class, () -> store.issue("Client", null, Set.of(), "", ""));
        assertThrows(IllegalArgumentException.class, () -> store.issue("Client", Role.OPERATOR,
                Set.of(1), "relative", ""));
        assertThrows(IllegalArgumentException.class, () -> store.issue("Client", Role.OPERATOR,
                Set.of(1), directory.getRoot().toString(), ""));
        assertThrows(IllegalArgumentException.class, () -> store.issue("Client", Role.OPERATOR,
                Set.of(1), directory.resolve("missing").toString(), ""));
        assertThrows(IllegalArgumentException.class, () -> store.issue("Client", Role.OPERATOR,
                Set.of(1), "", "/"));
        assertThrows(IllegalArgumentException.class, () -> store.issue("Client", Role.OPERATOR,
                Set.of(1), "", "/srv/../etc"));
        assertThrows(IllegalArgumentException.class, () -> store.issue("Client", Role.OPERATOR,
                Set.of(1), "", "srv"));
    }

    @Test
    void auditsAreBoundedRedactedAndAttributedAfterRevocation() {
        McpStore store = new McpStore(directory);
        Issued issued = store.issue("Automation", Role.OPERATOR, Set.of(3), "", "");
        for (int i = 0; i < 500; i++) {
            store.audit(null, "operation", "result", i);
        }
        store.audit(issued.client().id(), "tools/call\nlist_hosts", "Bearer " + issued.token(), 501);
        store.revoke(issued.client().id());

        List<Audit> history = new McpStore(directory).history();
        assertEquals(500, history.size());
        Audit latest = history.getFirst();
        assertTrue(latest.client().startsWith("Automation"));
        assertTrue(latest.client().contains(issued.client().id()));
        assertEquals("tools/call list_hosts", latest.operation());
        assertEquals("[redacted]", latest.result());
        assertEquals(501, latest.durationMs());
        assertEquals(1, history.getLast().durationMs());
    }

    @Test void editingPreservesTheTokenAndInvalidatesOldPermissions() {
        McpStore store = new McpStore(directory);
        Issued initial = store.issue("Test", Role.OPERATOR, Set.of(1), "", "/app");
        assertEquals(initial, store.reveal(initial.client()).orElseThrow());
        Client limited = store.update(initial.client(), "QA", Role.READ_ONLY, Set.of(2), "", "/srv",
                Set.of("list_servers"), Set.of(), Set.of("test"));
        assertFalse(store.active(initial.client()));
        assertEquals(limited, store.authenticate(initial.token()));
        assertThrows(IllegalStateException.class, () -> store.reveal(initial.client()));
        assertEquals(initial.token(), new McpStore(directory).reveal(limited).orElseThrow().token());
        assertThrows(IllegalArgumentException.class, () -> store.update(limited, "QA", Role.READ_ONLY, Set.of(2),
                "", "/srv", Set.of("rollback"), Set.of(), Set.of()));
        Client empty = store.update(limited, "QA", Role.READ_ONLY, Set.of(2), "", "/srv",
                Set.of(), Set.of(), Set.of());
        assertTrue(NetworkTools.allowed(store.authenticate(initial.token()), true).isEmpty());
        assertEquals(initial.token(), store.reveal(empty).orElseThrow().token());
        store.revoke(empty.id());
        assertThrows(IllegalStateException.class, () -> store.reveal(empty));
        assertNull(store.authenticate(initial.token()));
    }
}
