package com.easy.deploy.core.reader.manager.db;

import com.easy.deploy.core.reader.beans.config.EasyHostHookConfig;
import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sqlite.SQLiteDataSource;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.*;

class HostDAOSaveWithHookTest {
    @TempDir
    Path tempDir;

    private HostDAO hostDAO;
    private String jdbcUrl;

    @BeforeEach
    void setUp() throws Exception {
        jdbcUrl = "jdbc:sqlite:" + tempDir.resolve("hosts.db");
        try (Connection connection = DriverManager.getConnection(jdbcUrl); Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE easy_host_env(env TEXT PRIMARY KEY)");
            statement.execute("CREATE TABLE easy_host(" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT, env TEXT, ip TEXT, port TEXT, display_name TEXT, " +
                    "username TEXT, password TEXT, server_base_dir TEXT, backup_dir TEXT, auth_type TEXT, " +
                    "private_key_path TEXT, passphrase TEXT, channel_type TEXT, jump_host TEXT, jump_port TEXT, " +
                    "jump_username TEXT, jump_auth_type TEXT, jump_password TEXT, jump_private_key_path TEXT, " +
                    "jump_passphrase TEXT, agent_relay_url TEXT, agent_id TEXT, agent_token TEXT, " +
                    "allow_legacy_rsa_host_key INTEGER DEFAULT 0, jump_allow_legacy_rsa_host_key INTEGER DEFAULT 0)");
            statement.execute("CREATE TABLE easy_host_hook(" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT, host_id INTEGER, pre_hook TEXT, post_hook TEXT, " +
                    "hook_timeout_seconds INTEGER, incremental_sync_enabled INTEGER)");
        }
        SQLiteDataSource dataSource = new SQLiteDataSource();
        dataSource.setUrl(jdbcUrl);
        hostDAO = new HostDAO();
        hostDAO.setDataSource(dataSource);
    }

    private HostServerConfig host() {
        HostServerConfig host = new HostServerConfig();
        host.setEnv("dev");
        host.setIp("10.0.0.12");
        host.setPort("22");
        host.setDisplayName("api-01");
        host.setUsername("deploy");
        host.setPassword("secret");
        host.setBaseDir("/opt/app");
        host.setBackupDir("/opt/app/backup");
        host.setAuthType(HostServerConfig.AUTH_TYPE_PASSWORD);
        host.setChannelType(HostServerConfig.CHANNEL_TYPE_SFTP);
        return host;
    }

    private EasyHostHookConfig hook() {
        EasyHostHookConfig hook = new EasyHostHookConfig();
        hook.setPreHook("mvn -version");
        hook.setPostHook("touch restart");
        hook.setHookTimeoutSeconds(120);
        hook.setIncrementalSyncEnabled(true);
        return hook;
    }

    @Test
    void policySurvivesBothSavePathsAndCanBeDisabledIndependently() {
        HostServerConfig host = host();
        host.setJumpHost("jump");
        host.setAllowLegacyRsaHostKey(true);
        host.setId(hostDAO.saveWithHook(host, hook()));
        HostServerConfig saved = hostDAO.findByEnv("dev").getFirst();
        assertTrue(saved.isAllowLegacyRsaHostKey());
        assertFalse(saved.isJumpAllowLegacyRsaHostKey());
        saved.setAllowLegacyRsaHostKey(false);
        saved.setJumpAllowLegacyRsaHostKey(true);
        hostDAO.saveWithHook(saved, hook());
        var updated = hostDAO.findAllGroupByEnv().get("dev").getHostServerConfigList().getFirst();
        assertFalse(updated.isAllowLegacyRsaHostKey());
        assertTrue(updated.isJumpAllowLegacyRsaHostKey());
        updated.setJumpAllowLegacyRsaHostKey(false);
        hostDAO.update(updated);
        assertFalse(hostDAO.findByEnv("dev").getFirst().isJumpAllowLegacyRsaHostKey());
    }

    @Test
    void savesHostAndHookAtomically() throws Exception {
        int hostId = hostDAO.saveWithHook(host(), hook());
        assertTrue(hostId > 0);
        assertEquals(1, hostDAO.findByEnv("dev").size());
        try (Connection connection = DriverManager.getConnection(jdbcUrl); Statement statement = connection.createStatement();
             var rs = statement.executeQuery("SELECT pre_hook, post_hook, hook_timeout_seconds, incremental_sync_enabled " +
                     "FROM easy_host_hook WHERE host_id=" + hostId)) {
            assertTrue(rs.next());
            assertEquals("mvn -version", rs.getString(1));
            assertEquals("touch restart", rs.getString(2));
            assertEquals(120, rs.getInt(3));
            assertEquals(1, rs.getInt(4));
        }
    }

    @Test
    void hookFailureRollsBackHostInsert() throws Exception {
        // 删除钩子表使钩子保存失败，验证主机记录同样回滚
        try (Connection connection = DriverManager.getConnection(jdbcUrl); Statement statement = connection.createStatement()) {
            statement.execute("DROP TABLE easy_host_hook");
        }
        assertThrows(RuntimeException.class, () -> hostDAO.saveWithHook(host(), hook()));
        assertEquals(0, hostDAO.findByEnv("dev").size());
    }

    @Test
    void hookFailureRollsBackHostUpdate() throws Exception {
        int hostId = hostDAO.saveWithHook(host(), hook());
        try (Connection connection = DriverManager.getConnection(jdbcUrl); Statement statement = connection.createStatement()) {
            statement.execute("DROP TABLE easy_host_hook");
        }
        HostServerConfig updated = host();
        updated.setId(hostId);
        updated.setDisplayName("api-02");
        assertThrows(RuntimeException.class, () -> hostDAO.saveWithHook(updated, hook()));
        // 更新被回滚，原有记录保持不变
        assertEquals("api-01", hostDAO.findByEnv("dev").get(0).getDisplayName());
    }
}
