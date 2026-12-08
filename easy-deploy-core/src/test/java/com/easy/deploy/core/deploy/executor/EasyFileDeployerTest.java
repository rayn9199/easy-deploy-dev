package com.easy.deploy.core.deploy.executor;

import com.easy.deploy.config.DeployProperties;
import com.easy.deploy.core.deploy.bean.EasyDeployFile;
import com.easy.deploy.core.deploy.channel.RemoteSessionFactory;
import com.easy.deploy.core.deploy.event.EasyDeployListener;
import com.easy.deploy.core.deploy.manager.backup.EasyBackupManager;
import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.easy.deploy.core.reader.init.EasyDatabaseInit;
import com.easy.deploy.core.reader.manager.db.DBManager;
import com.easy.deploy.core.ssh.EasySshClient;
import com.easy.deploy.core.support.EmbeddedSshServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sqlite.SQLiteDataSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 部署主流程集成测试：真实走 JSch → 嵌入式 SSH 服务器（SFTP+exec），
 * 覆盖并发上传、备份记录（is_new）、增量跳过。
 */
class EasyFileDeployerTest {

    @TempDir
    static Path tempDir;

    static EmbeddedSshServer server;
    static EasySshClient sshClient;
    static EasyBackupManager backupManager;
    static DBManager dbManager;
    static Path backupDir;

    Path remoteDir;

    @BeforeAll
    static void setUp() throws Exception {
        System.setProperty("easy.deploy.home", tempDir.resolve("home").toString());
        EasySshClient.setUnknownHostKeyCallback((host, alg, fp) -> true);

        server = new EmbeddedSshServer(tempDir.resolve("server"));
        backupDir = Files.createDirectories(server.getRoot().resolve("backup"));

        SQLiteDataSource dataSource = new SQLiteDataSource();
        dataSource.setUrl("jdbc:sqlite:" + tempDir.resolve("setting.db"));
        dbManager = new DBManager();
        dbManager.setDataSource(dataSource);
        new EasyDatabaseInit(dbManager).init();

        sshClient = new EasySshClient();
        backupManager = new EasyBackupManager();
        backupManager.setDbManager(dbManager);
        backupManager.setChannelFactory(new RemoteSessionFactory(sshClient));
        backupManager.setDeployProperties(new DeployProperties());

        EasyFileDeployer deployer = new EasyFileDeployer();
        deployer.setEasyBackupManager(backupManager);
        deployer.setChannelFactory(new RemoteSessionFactory(sshClient));
        deployer.setDeployProperties(new DeployProperties());
    }

    @AfterAll
    static void tearDown() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @org.junit.jupiter.api.BeforeEach
    void resetState() throws Exception {
        // 每个用例独立的远端目录与备份账本，避免互相影响
        remoteDir = Files.createDirectories(server.getRoot().resolve("remote" + System.nanoTime()));
        dbManager.update("DELETE FROM easy_backup_file_list");
        dbManager.update("DELETE FROM easy_backup_task");
    }

    private List<EasyDeployFile> localFiles(int count, String content) throws Exception {
        Path localDir = Files.createDirectories(tempDir.resolve("local" + System.nanoTime()));
        List<EasyDeployFile> files = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            Path local = localDir.resolve("f" + i + ".txt");
            Files.writeString(local, content + "-" + i);
            EasyDeployFile file = new EasyDeployFile();
            file.setLocalBinaryFileAbsPath(local.toString());
            file.setRemoteFilePath("sub/f" + i + ".txt");
            file.setLocalBinaryLastModifyTime(Files.getLastModifiedTime(local).toMillis());
            files.add(file);
        }
        return files;
    }

    private void deployAndWait(List<EasyDeployFile> files, HostServerConfig host) throws Exception {
        CountDownLatch latch = new CountDownLatch(1);
        EasyDeployListener listener = event -> latch.countDown();
        EasyFileDeployer.addHostDeploySuccessListener(listener);
        try {
            EasyFileDeployer.deploy(files, List.of(host), false);
            assertTrue(latch.await(90, TimeUnit.SECONDS), "deploy did not finish in time");
        } finally {
            EasyFileDeployer.removeHostDeploySuccessListener(listener);
        }
    }

    @Test
    void deployUploadsFilesAndRecordsNewAndExistingBackups() throws Exception {
        List<EasyDeployFile> files = localFiles(8, "v1");
        // 预置一个同名远端文件（内容不同）→ 应被备份（is_new=0）
        Path existing = remoteDir.resolve("sub/f0.txt");
        Files.createDirectories(existing.getParent());
        Files.writeString(existing, "old-content");

        HostServerConfig host = server.hostConfig(server.sftpPath(remoteDir), server.sftpPath(backupDir));
        deployAndWait(files, host);

        // 远端内容已更新
        for (int i = 0; i < 8; i++) {
            assertEquals("v1-" + i, Files.readString(remoteDir.resolve("sub/f" + i + ".txt")));
        }
        // 备份记录：f0 是覆盖（is_new=0），其余是新增（is_new=1）
        List<Map<String, Object>> rows = dbManager.query(
                "select abs_source_path, is_new from easy_backup_file_list order by abs_source_path", new Object[]{});
        assertEquals(8, rows.size());
        for (Map<String, Object> row : rows) {
            String source = String.valueOf(row.get("abs_source_path"));
            int isNew = Integer.parseInt(String.valueOf(row.get("is_new")));
            if (source.endsWith("f0.txt")) {
                assertEquals(0, isNew);
            } else {
                assertEquals(1, isNew);
            }
        }
        // f0 的旧内容已备份到远端备份目录
        Path backupCopy = Files.walk(backupDir)
                .filter(p -> p.getFileName().toString().equals("f0.txt"))
                .findFirst().orElseThrow();
        assertEquals("old-content", Files.readString(backupCopy));
    }

    @Test
    void secondDeploySkipsUnchangedFiles() throws Exception {
        List<EasyDeployFile> files = localFiles(5, "same");
        HostServerConfig host = server.hostConfig(server.sftpPath(remoteDir), server.sftpPath(backupDir));
        deployAndWait(files, host);

        Integer fileRowsBefore = dbManager.getJdbcTemplate()
                .queryForObject("SELECT COUNT(*) FROM easy_backup_file_list", Integer.class);

        // 二次部署：内容一致 → 增量全部跳过 → 不产生新的备份文件记录
        deployAndWait(files, host);

        Integer fileRowsAfter = dbManager.getJdbcTemplate()
                .queryForObject("SELECT COUNT(*) FROM easy_backup_file_list", Integer.class);
        assertEquals(fileRowsBefore, fileRowsAfter);
    }
}
