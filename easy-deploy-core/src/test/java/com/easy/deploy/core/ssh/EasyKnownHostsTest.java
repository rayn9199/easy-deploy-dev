package com.easy.deploy.core.ssh;

import com.jcraft.jsch.HostKey;
import com.jcraft.jsch.HostKeyRepository;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EasyKnownHostsTest {

    /**
     * 可编程的底层仓库
     */
    static class FakeRepository implements HostKeyRepository {
        int checkResult = NOT_INCLUDED;
        final List<HostKey> added = new ArrayList<>();

        @Override
        public int check(String host, byte[] key) {
            return checkResult;
        }

        @Override
        public void add(HostKey hostKey, com.jcraft.jsch.UserInfo userInfo) {
            added.add(hostKey);
        }

        @Override
        public void remove(String host, String type) {
        }

        @Override
        public void remove(String host, String type, byte[] key) {
        }

        @Override
        public String getKnownHostsRepositoryID() {
            return "fake";
        }

        @Override
        public HostKey[] getHostKey() {
            return new HostKey[0];
        }

        @Override
        public HostKey[] getHostKey(String host, String type) {
            return new HostKey[0];
        }
    }

    /**
     * 构造合法的 ed25519 主机密钥 blob：string("ssh-ed25519") + string(32字节公钥)
     */
    static byte[] ed25519Blob() {
        byte[] alg = "ssh-ed25519".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        byte[] key = new byte[32];
        for (int i = 0; i < key.length; i++) {
            key[i] = (byte) i;
        }
        ByteBuffer buffer = ByteBuffer.allocate(4 + alg.length + 4 + key.length);
        buffer.putInt(alg.length).put(alg).putInt(key.length).put(key);
        return buffer.array();
    }

    @Test
    void unknownHostAcceptedByCallbackIsAddedAndTrusted() {
        FakeRepository delegate = new FakeRepository();
        byte[] blob = ed25519Blob();
        EasyKnownHosts knownHosts = new EasyKnownHosts(delegate, (host, alg, fp) -> {
            assertEquals("ssh-ed25519", alg);
            assertEquals(43, fp.length());
            return true;
        });
        assertEquals(HostKeyRepository.OK, knownHosts.check("1.2.3.4", blob));
        assertEquals(1, delegate.added.size());
        assertFalse(knownHosts.isRejected());
    }

    @Test
    void unknownHostRejectedByCallbackFailsConnection() {
        FakeRepository delegate = new FakeRepository();
        EasyKnownHosts knownHosts = new EasyKnownHosts(delegate, (host, alg, fp) -> false);
        assertEquals(HostKeyRepository.CHANGED, knownHosts.check("1.2.3.4", ed25519Blob()));
        assertTrue(delegate.added.isEmpty());
        assertTrue(knownHosts.isRejected());
    }

    @Test
    void unknownHostWithoutCallbackIsRejected() {
        FakeRepository delegate = new FakeRepository();
        EasyKnownHosts knownHosts = new EasyKnownHosts(delegate, null);
        assertEquals(HostKeyRepository.CHANGED, knownHosts.check("1.2.3.4", ed25519Blob()));
        assertTrue(knownHosts.isRejected());
    }

    @Test
    void knownHostResultPassesThrough() {
        FakeRepository delegate = new FakeRepository();
        delegate.checkResult = HostKeyRepository.OK;
        EasyKnownHosts knownHosts = new EasyKnownHosts(delegate, null);
        assertEquals(HostKeyRepository.OK, knownHosts.check("1.2.3.4", ed25519Blob()));
        assertFalse(knownHosts.isRejected());

        delegate.checkResult = HostKeyRepository.CHANGED;
        assertEquals(HostKeyRepository.CHANGED, knownHosts.check("1.2.3.4", ed25519Blob()));
        // 密钥变更不算"用户拒绝"路径
        assertFalse(knownHosts.isRejected());
    }
}
