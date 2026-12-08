package com.easy.deploy.core.deploy.incremental;

import com.easy.deploy.core.deploy.bean.EasyDeployFile;
import com.easy.deploy.core.deploy.channel.RemoteOperations;
import com.easy.deploy.core.deploy.channel.RemoteSession;
import com.easy.deploy.core.deploy.channel.sftp.SftpRemoteSession;
import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.easy.deploy.core.ssh.EasySshClient;
import com.easy.deploy.core.support.EmbeddedSshServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EasyFileChangeDetectorTest {

    @TempDir
    static Path tempDir;

    static EmbeddedSshServer server;
    static EasySshClient sshClient;
    static RemoteSession session;
    static HostServerConfig host;
    static Path remoteDir;

    @BeforeAll
    static void setUp() throws Exception {
        System.setProperty("easy.deploy.home", tempDir.resolve("home").toString());
        // 集成测试信任嵌入式服务器的主机密钥
        EasySshClient.setUnknownHostKeyCallback((host, alg, fp) -> true);
        server = new EmbeddedSshServer(tempDir.resolve("server"));
        remoteDir = Files.createDirectories(server.getRoot().resolve("remote"));
        Path backupDir = Files.createDirectories(server.getRoot().resolve("backup"));
        host = server.hostConfig(server.sftpPath(remoteDir), server.sftpPath(backupDir));
        sshClient = new EasySshClient();
        session = new SftpRemoteSession(sshClient, sshClient.openSession(host));
    }

    @AfterAll
    static void tearDown() {
        if (session != null) {
            session.close();
        }
        if (server != null) {
            try {
                server.close();
            } catch (Exception ignored) {
                // 测试结束，忽略关闭异常
            }
        }
    }

    private EasyDeployFile localFile(String remoteRelative, String content) throws Exception {
        Path local = tempDir.resolve("local-" + remoteRelative.replace('/', '_'));
        Files.createDirectories(local.getParent());
        Files.writeString(local, content);
        EasyDeployFile file = new EasyDeployFile();
        file.setLocalBinaryFileAbsPath(local.toString());
        file.setRemoteFilePath(remoteRelative);
        file.setLocalBinaryLastModifyTime(Files.getLastModifiedTime(local).toMillis());
        return file;
    }

    @Test
    void classifiesAddedChangedSkipped() throws Exception {
        // 远程不存在 -> 新增
        EasyDeployFile added = localFile("a/new.txt", "brand new");
        // 大小相同内容不同 -> 变更
        Files.writeString(remoteDir.resolve("same-size.txt"), "AAAA");
        EasyDeployFile changed = localFile("same-size.txt", "BBBB");
        // 内容一致 -> 跳过
        Files.writeString(remoteDir.resolve("identical.txt"), "same-content");
        EasyDeployFile skipped = localFile("identical.txt", "same-content");

        RemoteOperations ops = session.newChannel();
        EasyChangeSummary summary;
        try {
            summary = new EasyFileChangeDetector().detect(ops, host,
                    List.of(added, changed, skipped));
        } finally {
            ops.close();
        }

        assertEquals(1, summary.getAddedFiles().size());
        assertEquals(1, summary.getChangedFiles().size());
        assertEquals(1, summary.getSkippedFiles().size());
        assertEquals("a/new.txt", summary.getAddedFiles().get(0).getRemoteFilePath());
        assertEquals("same-size.txt", summary.getChangedFiles().get(0).getRemoteFilePath());
        assertEquals("identical.txt", summary.getSkippedFiles().get(0).getRemoteFilePath());
    }

    @Test
    void parallelDetectMatchesSerial() throws Exception {
        java.util.List<EasyDeployFile> files = new java.util.ArrayList<>();
        for (int i = 0; i < 12; i++) {
            String name = "p" + i + ".txt";
            if (i % 2 == 0) {
                Files.writeString(remoteDir.resolve(name), "remote-" + i);
            }
            files.add(localFile(name, i % 3 == 0 ? "remote-" + i : "local-" + i));
        }
        EasyChangeSummary parallel = new EasyFileChangeDetector().detect(session, host, files, 4);
        assertEquals(files.size(), parallel.totalCount());
        // i%2==0 的文件远端存在：其中 i%3==0 的内容一致跳过，其余变更；i%2==1 的新增
        int expectedSkipped = 0, expectedChanged = 0, expectedAdded = 0;
        for (int i = 0; i < 12; i++) {
            if (i % 2 == 1) {
                expectedAdded++;
            } else if (i % 3 == 0) {
                expectedSkipped++;
            } else {
                expectedChanged++;
            }
        }
        assertEquals(expectedAdded, parallel.getAddedFiles().size());
        assertEquals(expectedChanged, parallel.getChangedFiles().size());
        assertEquals(expectedSkipped, parallel.getSkippedFiles().size());
    }

    @Test
    void missingLocalFileIsTreatedAsChanged() throws Exception {
        EasyDeployFile missing = new EasyDeployFile();
        missing.setLocalBinaryFileAbsPath(tempDir.resolve("does-not-exist.bin").toString());
        missing.setRemoteFilePath("gone.bin");
        RemoteOperations ops = session.newChannel();
        EasyChangeSummary summary;
        try {
            summary = new EasyFileChangeDetector().detect(ops, host, List.of(missing));
        } finally {
            ops.close();
        }
        assertTrue(summary.getChangedFiles().contains(missing));
    }
}
