package com.easy.deploy.core.deploy.channel.agent;

import com.easy.deploy.config.DeployProperties;
import com.easy.deploy.core.deploy.bean.EasyDeployFile;
import com.easy.deploy.core.deploy.bean.EasyBackupTask;
import com.easy.deploy.core.deploy.channel.RemoteChannelException;
import com.easy.deploy.core.deploy.channel.RemoteOperations;
import com.easy.deploy.core.deploy.channel.RemoteSession;
import com.easy.deploy.core.deploy.channel.RemoteSessionFactory;
import com.easy.deploy.core.deploy.event.EasyDeployListener;
import com.easy.deploy.core.deploy.executor.EasyFileDeployer;
import com.easy.deploy.core.deploy.manager.backup.EasyBackupManager;
import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.easy.deploy.core.reader.init.EasyDatabaseInit;
import com.easy.deploy.core.reader.manager.db.DBManager;
import com.easy.deploy.agent.agent.AgentRunner;
import com.easy.deploy.agent.relay.RelayServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sqlite.SQLiteDataSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Agent 通道全链路集成测试：进程内 relay（任务队列）+ agent（拉取执行），
 * 覆盖部署上传、增量跳过、备份回滚、白名单根目录约束。
 */
class EasyAgentChannelTest {

    private static final String TOKEN = "test-token";
    private static final String AGENT_ID = "agent-1";

    @TempDir
    static Path tempDir;

    static RelayServer relay;
    static AgentRunner agentRunner;
    static DBManager dbManager;
    static EasyBackupManager backupManager;
    static RemoteSessionFactory channelFactory;
    static Path remoteDir;
    static Path backupDir;
    static HostServerConfig host;

    @BeforeAll
    static void setUp() throws Exception {
        System.setProperty("easy.deploy.home", tempDir.resolve("home").toString());
        relay = new RelayServer("127.0.0.1", 0, TOKEN);
        remoteDir = Files.createDirectories(tempDir.resolve("remote"));
        backupDir = Files.createDirectories(tempDir.resolve("backup"));

        AgentRunner.AgentConfig agentConfig = new AgentRunner.AgentConfig();
        agentConfig.relayUrl = "http://127.0.0.1:" + relay.getPort();
        agentConfig.token = TOKEN;
        agentConfig.agentId = AGENT_ID;
        agentConfig.roots = List.of(tempDir);
        agentConfig.pollIntervalSeconds = 1;
        agentConfig.heartbeatSeconds = 2;
        agentRunner = new AgentRunner(agentConfig);
        Thread agentThread = new Thread(agentRunner::run, "test-agent");
        agentThread.setDaemon(true);
        agentThread.start();

        SQLiteDataSource dataSource = new SQLiteDataSource();
        dataSource.setUrl("jdbc:sqlite:" + tempDir.resolve("setting.db"));
        dbManager = new DBManager();
        dbManager.setDataSource(dataSource);
        new EasyDatabaseInit(dbManager).init();
        // 回滚按 ip/port/username 关联主机配置：插入 agent 通道的主机行
        dbManager.updateWithParams(
                "INSERT INTO easy_host (env, ip, port, username, password, server_base_dir, backup_dir, " +
                        "channel_type, agent_relay_url, agent_id, agent_token) VALUES (?,?,?,?,?,?,?,?,?,?,?)",
                "dev", "agent-embedded", "0", "tester", "x",
                remoteDir.toString(), backupDir.toString(),
                HostServerConfig.CHANNEL_TYPE_AGENT, "http://127.0.0.1:" + relay.getPort(), AGENT_ID, TOKEN);

        channelFactory = new RemoteSessionFactory(new com.easy.deploy.core.ssh.EasySshClient());
        backupManager = new EasyBackupManager();
        backupManager.setDbManager(dbManager);
        backupManager.setChannelFactory(channelFactory);
        backupManager.setDeployProperties(new DeployProperties());

        EasyFileDeployer deployer = new EasyFileDeployer();
        deployer.setEasyBackupManager(backupManager);
        deployer.setChannelFactory(channelFactory);
        deployer.setDeployProperties(new DeployProperties());

        host = new HostServerConfig();
        host.setIp("agent-embedded");
        host.setPort("0");
        host.setUsername("tester");
        host.setDisplayName("embedded-agent");
        host.setChannelType(HostServerConfig.CHANNEL_TYPE_AGENT);
        host.setAgentRelayUrl("http://127.0.0.1:" + relay.getPort());
        host.setAgentId(AGENT_ID);
        host.setAgentToken(TOKEN);
        host.setBaseDir(remoteDir.toString());
        host.setBackupDir(backupDir.toString());
    }

    @AfterAll
    static void tearDown() {
        if (agentRunner != null) {
            agentRunner.close();
        }
        if (relay != null) {
            relay.close();
        }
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

    private void deployAndWait(List<EasyDeployFile> files) throws Exception {
        CountDownLatch latch = new CountDownLatch(1);
        EasyDeployListener listener = event -> latch.countDown();
        EasyFileDeployer.addHostDeploySuccessListener(listener);
        try {
            EasyFileDeployer.deploy(files, List.of(host), false);
            assertTrue(latch.await(120, TimeUnit.SECONDS), "deploy did not finish in time");
        } finally {
            EasyFileDeployer.removeHostDeploySuccessListener(listener);
        }
    }

    @Test
    void deployThroughAgentAndRollbackDeletesNewFiles() throws Exception {
        List<EasyDeployFile> files = localFiles(3, "agent-v1");
        deployAndWait(files);

        // 上传内容到达 agent 本地（=目标机）
        for (int i = 0; i < 3; i++) {
            assertEquals("agent-v1-" + i, Files.readString(remoteDir.resolve("sub/f" + i + ".txt")));
        }

        // 二次部署：内容一致 → 增量全部跳过 → 不产生新的备份记录
        Integer rowsBefore = dbManager.getJdbcTemplate()
                .queryForObject("SELECT COUNT(*) FROM easy_backup_file_list", Integer.class);
        deployAndWait(files);
        Integer rowsAfter = dbManager.getJdbcTemplate()
                .queryForObject("SELECT COUNT(*) FROM easy_backup_file_list", Integer.class);
        assertEquals(rowsBefore, rowsAfter);

        // 回滚：选择最早的任务（首次部署，含 is_new=1 记录），经 agent 删除新增文件
        List<EasyBackupTask> tasks = backupManager.queryAllTaskInfo();
        assertFalse(tasks.isEmpty());
        String taskId = tasks.get(tasks.size() - 1).getTaskId();
        EasyBackupManager.RestoreResult restoreResult = backupManager.restore(taskId);
        assertTrue(restoreResult.isSuccess(), restoreResult.getMessage());
        for (int i = 0; i < 3; i++) {
            assertFalse(Files.exists(remoteDir.resolve("sub/f" + i + ".txt")));
        }
    }

    @Test
    void whitelistRejectsPathOutsideRoots() {
        RemoteSession session = channelFactory.open(host);
        RemoteOperations ops = session.newChannel();
        try {
            // 允许根目录之外的路径必须被拒绝（agent 端返回失败任务）
            assertThrows(RemoteChannelException.class, () -> ops.stat("/etc/passwd"));
            assertThrows(RemoteChannelException.class, () -> ops.mkdirs("/tmp/out-of-roots-dir"));
        } finally {
            ops.close();
            session.close();
        }
    }
}
