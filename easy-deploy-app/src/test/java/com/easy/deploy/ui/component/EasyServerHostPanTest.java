package com.easy.deploy.ui.component;

import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class EasyServerHostPanTest {
    @Test
    void selectionUsesStableDatabaseId() {
        HostServerConfig original = host(42, "dev", "old-name");
        HostServerConfig edited = host(42, "dev", "new-name");
        assertEquals("id:42", EasyServerHostPan.stableHostId(original));
        assertEquals(EasyServerHostPan.stableHostId(original), EasyServerHostPan.stableHostId(edited));
        assertNotEquals(EasyServerHostPan.stableHostId(original), EasyServerHostPan.stableHostId(host(43, "dev", "new-name")));
    }

    @Test
    void displayFallsBackToConnectionIdentity() {
        HostServerConfig host = host(1, "dev", "");
        assertEquals("deploy@10.0.0.12:22", EasyServerHostPan.displayName(host));
        host.setDisplayName("api-01");
        assertEquals("api-01", EasyServerHostPan.displayName(host));
    }

    private static HostServerConfig host(int id, String env, String displayName) {
        HostServerConfig host = new HostServerConfig();
        host.setId(id);
        host.setEnv(env);
        host.setIp("10.0.0.12");
        host.setPort("22");
        host.setUsername("deploy");
        host.setDisplayName(displayName);
        return host;
    }
}
