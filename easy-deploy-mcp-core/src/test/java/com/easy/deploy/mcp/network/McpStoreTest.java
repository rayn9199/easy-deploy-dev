package com.easy.deploy.mcp.network;

import com.easy.deploy.mcp.network.McpApi.Audit;
import com.easy.deploy.mcp.network.McpApi.Client;
import com.easy.deploy.mcp.network.McpApi.Issued;
import com.easy.deploy.mcp.network.McpApi.Role;
import com.easy.deploy.mcp.network.McpApi.Settings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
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
}
