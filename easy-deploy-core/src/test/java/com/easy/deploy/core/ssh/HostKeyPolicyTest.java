package com.easy.deploy.core.ssh;

import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.easy.deploy.core.support.EmbeddedSshServer;
import com.jcraft.jsch.JSch;
import com.jcraft.jsch.JSchAlgoNegoFailException;
import com.jcraft.jsch.Session;
import org.apache.sshd.common.signature.BuiltinSignatures;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class HostKeyPolicyTest {
    @TempDir Path temp;
    private final EasySshClient client = new EasySshClient();
    private String previousHome;

    @BeforeEach
    void setup() {
        previousHome = System.setProperty("easy.deploy.home", temp.resolve("home").toString());
        EasySshClient.setUnknownHostKeyCallback((host, algorithm, fingerprint) -> true);
    }

    @AfterEach
    void cleanup() {
        EasySshClient.setUnknownHostKeyCallback(null);
        if (previousHome == null) System.clearProperty("easy.deploy.home");
        else System.setProperty("easy.deploy.home", previousHome);
    }

    @Test
    void networkCallsRequireAnAlreadyTrustedKey() throws Exception {
        try (var server = new EmbeddedSshServer(temp)) {
            var config = server.hostConfig("/app", "/backup");
            assertThrows(EasySshException.class, () -> EasySshClient.withKnownHostsOnly(() -> client.openSession(config)));
            // Ordinary desktop connections still use the callback after a failed network call.
            client.openSession(config).disconnect();
            EasySshClient.withKnownHostsOnly(() -> client.openSession(config)).disconnect();
        }
    }

    @Test
    void suggestCompatibilityOnlyWhenTheServerOffersTheExactRsaAlgorithm() {
        HostServerConfig config = new HostServerConfig();
        assertFalse(HostKeyNegotiationException.canOfferCompatibility(config, "ssh-dss"));
        assertFalse(HostKeyNegotiationException.canOfferCompatibility(config, "ssh-rsa-cert-v01@openssh.com"));
        assertTrue(HostKeyNegotiationException.canOfferCompatibility(config, "ssh-rsa,ssh-dss"));
        config.setAllowLegacyRsaHostKey(true);
        assertFalse(HostKeyNegotiationException.canOfferCompatibility(config, "ssh-rsa,ssh-dss"));
    }

    @Test
    void compatibilityIsLocalToOneSessionAndStillChecksHostTrust() throws Exception {
        String defaults = JSch.getConfig("server_host_key");
        try (var server = new EmbeddedSshServer(temp, false, List.of(BuiltinSignatures.rsa))) {
            HostServerConfig config = server.hostConfig("/app", "/backup");
            var error = assertThrows(HostKeyNegotiationException.class, () -> client.openSession(config));
            assertFalse(error.isJumpHost());
            assertTrue(error.isCompatibilityAvailable());
            assertFalse(error.getMessage().contains("jschProposal"));
            assertInstanceOf(JSchAlgoNegoFailException.class, error.getCause());
            config.setAllowLegacyRsaHostKey(true);
            EasySshClient.setUnknownHostKeyCallback(null);
            assertThrows(EasySshException.class, () -> client.openSession(config));
            EasySshClient.setUnknownHostKeyCallback((host, algorithm, fingerprint) -> true);
            Session session = client.openSession(config);
            try {
                assertEquals("ssh-rsa", session.getServerHostKeyAlgorithm());
                assertEquals(defaults + ",ssh-rsa", session.getConfig("server_host_key"));
                assertEquals("yes", session.getConfig("StrictHostKeyChecking"));
                assertEquals(JSch.getConfig("PubkeyAcceptedAlgorithms"), session.getConfig("PubkeyAcceptedAlgorithms"));
            } finally {
                session.disconnect();
            }
            assertEquals(defaults, JSch.getConfig("server_host_key"));
            config.setAllowLegacyRsaHostKey(false);
            assertThrows(HostKeyNegotiationException.class, () -> client.openSession(config));
        }
    }

    @Test
    void modernRsaSignaturesWinEvenWhenServerPrefersSha1() throws Exception {
        try (var server = new EmbeddedSshServer(temp, false, List.of(BuiltinSignatures.rsa, BuiltinSignatures.rsaSHA256))) {
            var config = server.hostConfig("/app", "/backup");
            config.setAllowLegacyRsaHostKey(true);
            Session session = client.openSession(config);
            try {
                assertEquals("rsa-sha2-256", session.getServerHostKeyAlgorithm());
            } finally {
                session.disconnect();
            }
        }
    }

    @Test
    void jumpAndTargetRequireSeparateOptIns() throws Exception {
        try (var jump = new EmbeddedSshServer(temp.resolve("jump"), true, List.of(BuiltinSignatures.rsa));
             var target = new EmbeddedSshServer(temp.resolve("target"), false, List.of(BuiltinSignatures.rsa))) {
            var config = target.hostConfig("/app", "/backup");
            config.setJumpHost("127.0.0.1");
            config.setJumpPort(String.valueOf(jump.getPort()));
            config.setJumpUsername(EmbeddedSshServer.USERNAME);
            config.setJumpPassword(EmbeddedSshServer.PASSWORD);
            config.setAllowLegacyRsaHostKey(true);
            assertTrue(assertThrows(HostKeyNegotiationException.class, () -> client.openSession(config)).isJumpHost());
            config.setJumpAllowLegacyRsaHostKey(true);
            config.setAllowLegacyRsaHostKey(false);
            assertFalse(assertThrows(HostKeyNegotiationException.class, () -> client.openSession(config)).isJumpHost());
            config.setAllowLegacyRsaHostKey(true);
            client.openSession(config).disconnect();
        }
    }
}
