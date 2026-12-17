package com.easy.deploy.core.deploy.manager.backup;

import com.easy.deploy.config.DeployProperties;
import com.easy.deploy.core.deploy.bean.EasyBackupTask;
import com.easy.deploy.core.deploy.channel.RemoteSessionFactory;
import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.easy.deploy.core.reader.init.EasyDatabaseInit;
import com.easy.deploy.core.reader.manager.db.DBManager;
import com.easy.deploy.core.ssh.EasySshClient;
import com.easy.deploy.core.support.EmbeddedSshServer;
import com.easy.deploy.core.util.LocalUserResolver;
import org.apache.sshd.common.signature.BuiltinSignatures;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sqlite.SQLiteDataSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 备份/回滚集成测试：整任务与部分回滚、新增文件回滚删除、保留策略清理、按操作人过滤。
 */
class EasyBackupManagerTest {

    @TempDir
    static Path tempDir;

    static EmbeddedSshServer server;
    static EasySshClient sshClient;
    static EasyBackupManager backupManager;
    static DBManager dbManager;
    static Path remoteDir;
    static Path backupDir;
    static HostServerConfig host;

    @BeforeAll
    static void setUp() throws Exception {
        System.setProperty("easy.deploy.home", tempDir.resolve("home").toString());
        EasySshClient.setUnknownHostKeyCallback((host, alg, fp) -> true);

        server = new EmbeddedSshServer(tempDir.resolve("server"));
        remoteDir = Files.createDirectories(server.getRoot().resolve("remote"));
        backupDir = Files.createDirectories(server.getRoot().resolve("backup"));
        host = server.hostConfig(server.sftpPath(remoteDir), server.sftpPath(backupDir));

        SQLiteDataSource dataSource = new SQLiteDataSource();
        dataSource.setUrl("jdbc:sqlite:" + tempDir.resolve("setting.db"));
        dbManager = new DBManager();
        dbManager.setDataSource(dataSource);
        new EasyDatabaseInit(dbManager).init();
        // 备份回滚需要按 ip/port/username 关联到主机配置
        dbManager.updateWithParams(
                "INSERT INTO easy_host (env, ip, port, username, password, server_base_dir, backup_dir) VALUES (?,?,?,?,?,?,?)",
                "dev", host.getIp(), host.getPort(), host.getUsername(), host.getPassword(),
                server.sftpPath(remoteDir), server.sftpPath(backupDir));
        // 保留策略测试使用独立用户名，与其他用例的任务隔离
        dbManager.updateWithParams(
                "INSERT INTO easy_host (env, ip, port, username, password, server_base_dir, backup_dir) VALUES (?,?,?,?,?,?,?)",
                "dev", host.getIp(), host.getPort(), "cleaner", host.getPassword(),
                server.sftpPath(remoteDir), server.sftpPath(backupDir));

        sshClient = new EasySshClient();
        backupManager = new EasyBackupManager();
        backupManager.setDbManager(dbManager);
        backupManager.setChannelFactory(new RemoteSessionFactory(sshClient));
        backupManager.setDeployProperties(new DeployProperties());
    }

    @AfterAll
    static void tearDown() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    private String newTask(String username, long timeMillis) {
        String taskId = backupManager.createBackupTask(host.getIp(), host.getPort(), username);
        dbManager.updateWithParams("UPDATE easy_backup_task SET backup_time=? WHERE id=?",
                String.valueOf(timeMillis), taskId);
        return taskId;
    }

    private void addFileRow(String taskId, String source, String backup, boolean isNew) {
        backupManager.saveBackupFileInfo(taskId, source, backup, isNew);
    }

    @Test
    void restoreLoadsBothRsaPoliciesFromTheSavedHost() throws Exception {
        try (var jump = new EmbeddedSshServer(tempDir.resolve("old-jump"), true, List.of(BuiltinSignatures.rsa));
             var target = new EmbeddedSshServer(tempDir.resolve("old-target"), false, List.of(BuiltinSignatures.rsa))) {
            HostServerConfig node = target.hostConfig("/remote", "/backup");
            dbManager.updateWithParams("""
                    INSERT INTO easy_host (env, ip, port, username, password, server_base_dir, backup_dir,
                        jump_host, jump_port, jump_username, jump_password,
                        allow_legacy_rsa_host_key, jump_allow_legacy_rsa_host_key)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 1, 1)
                    """, "dev", node.getIp(), node.getPort(), node.getUsername(), node.getPassword(),
                    node.getBaseDir(), node.getBackupDir(), "127.0.0.1", String.valueOf(jump.getPort()),
                    EmbeddedSshServer.USERNAME, EmbeddedSshServer.PASSWORD);
            Path source = Files.createDirectories(target.getRoot().resolve("remote")).resolve("file.txt");
            Path copy = Files.createDirectories(target.getRoot().resolve("backup")).resolve("file.txt");
            Files.writeString(source, "current");
            Files.writeString(copy, "old");
            String taskId = backupManager.createBackupTask(node.getIp(), node.getPort(), node.getUsername());
            addFileRow(taskId, target.sftpPath(source), target.sftpPath(copy), false);

            EasyBackupManager.RestoreResult result = backupManager.restore(taskId);
            assertTrue(result.isSuccess(), result.getMessage());
            assertEquals("old", Files.readString(source));
        }
    }

    @Test
    void restoreFullTaskRestoresModifiedAndDeletesNewFiles() throws Exception {
        // 覆盖文件：远端当前值 v2，备份里是 v1
        String sourceA = server.sftpPath(remoteDir.resolve("a.txt"));
        Path backupCopy = backupDir.resolve("u/2024-01-01/000000000/a.txt");
        Files.createDirectories(backupCopy.getParent());
        Files.writeString(backupCopy, "v1");
        Files.writeString(remoteDir.resolve("a.txt"), "v2");
        // 新增文件：远端存在，回滚应删除
        String sourceB = server.sftpPath(remoteDir.resolve("b.txt"));
        Files.writeString(remoteDir.resolve("b.txt"), "brand new");

        String taskId = newTask(EmbeddedSshServer.USERNAME, System.currentTimeMillis());
        addFileRow(taskId, sourceA, server.sftpPath(backupCopy), false);
        addFileRow(taskId, sourceB, server.sftpPath(backupDir.resolve("u/2024-01-01/000000000/b.txt")), true);

        EasyBackupManager.RestoreResult result = backupManager.restore(taskId);

        assertTrue(result.isSuccess(), result.getMessage());
        assertEquals("v1", Files.readString(remoteDir.resolve("a.txt")));
        assertFalse(Files.exists(remoteDir.resolve("b.txt")));
    }

    @Test
    void restorePartialOnlyTouchesSelectedFiles() throws Exception {
        String sourceA = server.sftpPath(remoteDir.resolve("p-a.txt"));
        String sourceB = server.sftpPath(remoteDir.resolve("p-b.txt"));
        Path backupCopyA = backupDir.resolve("u/2024-01-02/000000000/p-a.txt");
        Files.createDirectories(backupCopyA.getParent());
        Files.writeString(backupCopyA, "orig-a");
        Files.writeString(remoteDir.resolve("p-a.txt"), "cur-a");
        Files.writeString(remoteDir.resolve("p-b.txt"), "new-b");

        String taskId = newTask(EmbeddedSshServer.USERNAME, System.currentTimeMillis());
        addFileRow(taskId, sourceA, server.sftpPath(backupCopyA), false);
        addFileRow(taskId, sourceB, server.sftpPath(backupDir.resolve("u/2024-01-02/000000000/p-b.txt")), true);

        EasyBackupManager.RestoreResult result = backupManager.restore(taskId, List.of(sourceA));

        assertTrue(result.isSuccess(), result.getMessage());
        assertEquals(1, result.getSuccessFiles().size());
        assertEquals("orig-a", Files.readString(remoteDir.resolve("p-a.txt")));
        // 未选中的文件不受影响
        assertTrue(Files.exists(remoteDir.resolve("p-b.txt")));
    }

    @Test
    void cleanExpiredBackupsRemovesOldTasksBeyondKeepCount() throws Exception {
        long old = System.currentTimeMillis() - 40L * 24 * 3600 * 1000;
        String[] taskIds = new String[12];
        for (int i = 0; i < 12; i++) {
            // 独立用户名：与其他用例的任务隔离（保留策略按主机分组）
            taskIds[i] = newTask("cleaner", old + i);
            String source = server.sftpPath(remoteDir.resolve("clean-" + i + ".txt"));
            Path backupCopy = backupDir.resolve("cleaner/2024-01-01/t" + i + "/clean-" + i + ".txt");
            Files.createDirectories(backupCopy.getParent());
            Files.writeString(backupCopy, "x");
            addFileRow(taskIds[i], source, server.sftpPath(backupCopy), false);
        }

        backupManager.cleanExpiredBackups();

        Integer remaining = dbManager.getJdbcTemplate().queryForObject(
                "SELECT COUNT(*) FROM easy_backup_task WHERE host_username=?",
                Integer.class, "cleaner");
        // 保留最新 10 个（即使全部超期），删除最老的 2 个
        assertEquals(10, remaining);
        // 最老两个任务的远端备份目录也被删除
        assertFalse(Files.exists(backupDir.resolve("cleaner/2024-01-01/t0")));
        assertFalse(Files.exists(backupDir.resolve("cleaner/2024-01-01/t1")));
        assertTrue(Files.exists(backupDir.resolve("cleaner/2024-01-01/t11")));
    }

    @Test
    void createBackupTaskStoresLocalOperator() {
        String taskId = newTask("root", System.currentTimeMillis());

        String operator = dbManager.getJdbcTemplate().queryForObject(
                "SELECT operator_username FROM easy_backup_task WHERE id=?", String.class, taskId);

        assertEquals(LocalUserResolver.resolve("unknown"), operator);
    }

    @Test
    void queryTaskInfoByUserFiltersByOperatorUsername() {
        String aliceTaskId = newTask("root", System.currentTimeMillis());
        String bobTaskId = newTask("root", System.currentTimeMillis());
        dbManager.updateWithParams("UPDATE easy_backup_task SET operator_username=? WHERE id=?", "alice", aliceTaskId);
        dbManager.updateWithParams("UPDATE easy_backup_task SET operator_username=? WHERE id=?", "bob", bobTaskId);

        List<EasyBackupTask> aliceTasks = backupManager.queryTaskInfoByUser("alice");
        List<EasyBackupTask> allTasks = backupManager.queryTaskInfoByUser(null);

        assertEquals(1, aliceTasks.size());
        assertEquals(aliceTaskId, aliceTasks.get(0).getTaskId());
        assertEquals("root", aliceTasks.get(0).getHostInfo().getUsername());
        assertTrue(allTasks.size() >= 2);
    }
}
