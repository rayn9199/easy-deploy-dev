package com.easy.deploy.core.reader.manager.db;

import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sqlite.SQLiteDataSource;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HostDAOTest {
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

    @Test
    void keepsEmptyEnvironmentsAndDeletesEnvironmentData() throws Exception {
        hostDAO.ensureEnv("empty");
        hostDAO.ensureEnv("dev");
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
        int hostId = hostDAO.insert(host);
        assertTrue(hostId > 0);
        try (Connection connection = DriverManager.getConnection(jdbcUrl); Statement statement = connection.createStatement()) {
            statement.execute("INSERT INTO easy_host_hook(host_id, incremental_sync_enabled) VALUES(" + hostId + ", 1)");
        }

        assertEquals(2, hostDAO.findAllGroupByEnv().size());
        assertTrue(hostDAO.findAllGroupByEnv().containsKey("empty"));
        assertEquals(1, hostDAO.findAllGroupByEnv().get("dev").getHostServerConfigList().size());

        hostDAO.deleteEnv("dev");

        assertFalse(hostDAO.findAllGroupByEnv().containsKey("dev"));
        assertTrue(hostDAO.findAllGroupByEnv().containsKey("empty"));
        try (Connection connection = DriverManager.getConnection(jdbcUrl); Statement statement = connection.createStatement();
             var result = statement.executeQuery("SELECT COUNT(*) FROM easy_host_hook")) {
            assertTrue(result.next());
            assertEquals(0, result.getInt(1));
        }
    }
}
