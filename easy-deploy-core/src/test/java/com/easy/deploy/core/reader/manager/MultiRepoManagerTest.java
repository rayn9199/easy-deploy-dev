package com.easy.deploy.core.reader.manager;

import com.easy.deploy.core.reader.beans.config.MultiRepositoryConfig;
import com.easy.deploy.core.reader.beans.config.RepositoryConfig;
import com.easy.deploy.core.reader.constant.EasyRepoConstant;
import com.easy.deploy.core.reader.manager.db.DBManager;
import com.easy.deploy.core.reader.manager.db.RepoDAO;
import com.easy.deploy.core.reader.registry.ConfigRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sqlite.SQLiteDataSource;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 仓库保存与切换工作区解耦：saveOrUpdate 不得改变当前仓库
 */
class MultiRepoManagerTest {
    @TempDir
    Path tempDir;

    private MultiRepoManager manager;
    private Map<String, MultiRepositoryConfig> repoMap;

    @BeforeEach
    void setUp() throws Exception {
        String jdbcUrl = "jdbc:sqlite:" + tempDir.resolve("repos.db");
        try (Connection connection = DriverManager.getConnection(jdbcUrl); Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE easy_repo(repo TEXT PRIMARY KEY, type TEXT, local_repo_root TEXT, username TEXT, password TEXT)");
            statement.execute("CREATE TABLE easy_current_env(current_env TEXT, env_type TEXT)");
        }
        SQLiteDataSource dataSource = new SQLiteDataSource();
        dataSource.setUrl(jdbcUrl);
        DBManager dbManager = new DBManager();
        dbManager.setDataSource(dataSource);
        RepoDAO repoDAO = new RepoDAO();
        setField(repoDAO, "dbManager", dbManager);

        repoMap = new HashMap<>();
        manager = new MultiRepoManager(null);
        setField(manager, "repoDAO", repoDAO);
        setField(manager, "configRegistry", new ConfigRegistry());
        setField(manager, "repoConfigMap", repoMap);
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private MultiRepositoryConfig repo(String name) {
        MultiRepositoryConfig config = new MultiRepositoryConfig();
        config.setRepo(name);
        config.setType(EasyRepoConstant.REPO_TYPE_SVN);
        RepositoryConfig repositoryConfig = new RepositoryConfig();
        repositoryConfig.setLocalRepoRoot("/home/work/" + name);
        repositoryConfig.setUsername("user");
        repositoryConfig.setPassword("pass");
        config.setRepositoryConfig(repositoryConfig);
        return config;
    }

    @Test
    void saveOrUpdateDoesNotSwitchCurrentRepo() throws Exception {
        MultiRepositoryConfig current = repo("current");
        repoMap.put("current", current);
        manager.setCurrentRepo(current);

        manager.saveOrUpdate(repo("other"));

        assertEquals("current", manager.getCurrentRepo().getRepo());
        assertTrue(repoMap.containsKey("other"));
    }

    @Test
    void saveOrUpdateUpdatesExistingWithoutSwitching() throws Exception {
        MultiRepositoryConfig current = repo("current");
        repoMap.put("current", current);
        manager.setCurrentRepo(current);

        MultiRepositoryConfig edited = repo("current");
        edited.getRepositoryConfig().setLocalRepoRoot("/new/root");
        manager.saveOrUpdate(edited);

        assertEquals("current", manager.getCurrentRepo().getRepo());
        assertEquals("/new/root", repoMap.get("current").getRepositoryConfig().getLocalRepoRoot());
    }

    @Test
    void clearCurrentIfCurrentPersistsCleanup() throws Exception {
        MultiRepositoryConfig current = repo("current");
        repoMap.put("current", current);
        manager.setCurrentRepo(current);

        assertTrue(manager.clearCurrentIfCurrent("current"));
        assertNull(manager.getCurrentRepo());

        // 已持久化清理当前仓库标记
        RepoDAO repoDAO = (RepoDAO) getField(manager, "repoDAO");
        assertEquals("", repoDAO.getCurrentEnv("repo"));

        assertFalse(manager.clearCurrentIfCurrent("current"));
    }

    private static Object getField(Object target, String name) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }
}
