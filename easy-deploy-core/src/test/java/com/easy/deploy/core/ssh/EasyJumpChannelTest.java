package com.easy.deploy.core.ssh;

import com.easy.deploy.core.deploy.channel.RemoteOperations;
import com.easy.deploy.core.deploy.channel.RemoteSession;
import com.easy.deploy.core.deploy.channel.sftp.SftpRemoteSession;
import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.easy.deploy.core.support.EmbeddedSshServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 跳板（堡垒机）链路集成测试：桌面端 → 开启转发的嵌入式堡垒机 → 目标机。
 * 验证 direct-tcpip 串联会话上的 exec / SFTP 上传 / stat 全流程，以及跳板认证失败的行为。
 */
class EasyJumpChannelTest {

    @TempDir
    static Path tempDir;

    static EmbeddedSshServer bastion;
    static EmbeddedSshServer target;

    @BeforeAll
    static void setUp() throws Exception {
        System.setProperty("easy.deploy.home", tempDir.resolve("home").toString());
        EasySshClient.setUnknownHostKeyCallback((host, alg, fp) -> true);
        bastion = new EmbeddedSshServer(tempDir.resolve("bastion"), true);
        target = new EmbeddedSshServer(tempDir.resolve("target"));
    }

    @AfterAll
    static void tearDown() throws Exception {
        if (bastion != null) {
            bastion.close();
        }
        if (target != null) {
            target.close();
        }
    }

    /**
     * 目标机配置 + 跳板字段指向堡垒机
     */
    private HostServerConfig jumpHostConfig(String jumpPassword) {
        HostServerConfig host = target.hostConfig("/remote", "/backup");
        host.setJumpHost("127.0.0.1");
        host.setJumpPort(String.valueOf(bastion.getPort()));
        host.setJumpUsername(EmbeddedSshServer.USERNAME);
        host.setJumpPassword(jumpPassword);
        return host;
    }

    @Test
    void deployThroughBastionWorks() throws Exception {
        EasySshClient client = new EasySshClient();
        HostServerConfig host = jumpHostConfig(EmbeddedSshServer.PASSWORD);
        RemoteSession session = new SftpRemoteSession(client, client.openSession(host));
        RemoteOperations ops = session.newChannel();
        try {
            // 上传：经 direct-tcpip 串联的 SFTP 通道
            Path local = tempDir.resolve("jump-local.txt");
            Files.writeString(local, "via-jump");
            ops.mkdirs("/remote/sub");
            ops.upload(local, "/remote/sub/a.txt");
            assertEquals("via-jump", Files.readString(target.localPath("/remote/sub/a.txt")));
            assertTrue(ops.stat("/remote/sub/a.txt").exists());

            // exec 同样经串联会话到达目标机：md5 与本地上传内容一致
            EasySshExecResult md5 = session.exec("md5sum '/remote/sub/a.txt'", 10000);
            assertEquals(0, md5.getExitCode());
            String remoteMd5 = md5.getStdout().trim().split("\\s+")[0];
            assertEquals(md5Hex("via-jump"), remoteMd5);
        } finally {
            ops.close();
            session.close();
        }
    }

    @Test
    void wrongBastionPasswordIsRejected() {
        EasySshClient client = new EasySshClient();
        HostServerConfig host = jumpHostConfig("bad-password");
        assertThrows(EasySshException.class, () -> client.openSession(host));
    }

    private static String md5Hex(String content) throws Exception {
        java.security.MessageDigest digest = java.security.MessageDigest.getInstance("MD5");
        byte[] hash = digest.digest(content.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder();
        for (byte b : hash) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }
}
