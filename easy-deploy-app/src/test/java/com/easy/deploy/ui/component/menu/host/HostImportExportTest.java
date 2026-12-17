package com.easy.deploy.ui.component.menu.host;

import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.easy.deploy.core.reader.beans.config.MultiEnvHostServerConfig;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class HostImportExportTest {
    @Test
    void roundTripKeepsPoliciesSeparateAndEscapedValuesIntact() throws IOException {
        MultiEnvHostServerConfig group = new MultiEnvHostServerConfig();
        HostServerConfig target = new HostServerConfig();
        target.setIp("node-a");
        target.setDisplayName("nested } { \"allowLegacyRsaHostKey\"");
        target.setAllowLegacyRsaHostKey(true);
        HostServerConfig viaJump = new HostServerConfig();
        viaJump.setIp("node-b");
        viaJump.setJumpHost("gateway");
        viaJump.setJumpAllowLegacyRsaHostKey(true);
        group.setHostServerConfigList(List.of(target, viaJump));

        String json = HostImportExport.buildExportJson(Map.of("test", group));
        var data = HostImportExport.parseImportJson(json);
        assertEquals(2, data.size());
        var first = HostImportExport.toHostConfig(data.get(0));
        assertEquals(target.getDisplayName(), first.getDisplayName());
        assertTrue(first.isAllowLegacyRsaHostKey());
        assertFalse(first.isJumpAllowLegacyRsaHostKey());
        var second = HostImportExport.toHostConfig(data.get(1));
        assertFalse(second.isAllowLegacyRsaHostKey());
        assertTrue(second.isJumpAllowLegacyRsaHostKey());
        assertNotEquals(HostImportExport.legacyScope(data.get(0)), HostImportExport.legacyScope(data.get(1)));
    }

    @Test
    void onlyExplicitBooleansForActiveSshEndpointsCanOptIn() throws IOException {
        var data = HostImportExport.parseImportJson("""
                {"environments":[{"env":"test","hosts":[
                    {"ip":"old-format"},
                    {"ip":"wrong-type","allowLegacyRsaHostKey":"true","jumpHost":"gw","jumpAllowLegacyRsaHostKey":1},
                    {"ip":"no-jump","jumpAllowLegacyRsaHostKey":true},
                    {"ip":"agent","channelType":"agent","allowLegacyRsaHostKey":true},
                    {"ip":"nested","other":{"allowLegacyRsaHostKey":true}}
                ]}]}
                """);
        assertEquals(5, data.size());
        for (var item : data) {
            var host = HostImportExport.toHostConfig(item);
            assertFalse(host.isAllowLegacyRsaHostKey(), host.getIp());
            assertFalse(host.isJumpAllowLegacyRsaHostKey(), host.getIp());
            assertTrue(HostImportExport.legacyScope(item).isEmpty());
        }
    }
}
