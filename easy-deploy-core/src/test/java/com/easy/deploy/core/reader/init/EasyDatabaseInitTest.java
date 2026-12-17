package com.easy.deploy.core.reader.init;

import com.easy.deploy.core.reader.manager.db.DBManager;
import com.easy.deploy.core.util.LocalUserResolver;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sqlite.SQLiteDataSource;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;

class EasyDatabaseInitTest {

    @TempDir
    Path tempDir;

    @Test
    void legacyHostsStartInStandardModeAndKeepExplicitChoicesOnRestart() {
        SQLiteDataSource dataSource = new SQLiteDataSource();
        dataSource.setUrl("jdbc:sqlite:" + tempDir.resolve("legacy.db"));
        DBManager db = new DBManager();
        db.setDataSource(dataSource);
        db.update("CREATE TABLE easy_host(id INTEGER PRIMARY KEY, env TEXT, ip TEXT, port TEXT, username TEXT)");
        db.update("INSERT INTO easy_host VALUES(1, 'dev', 'server', '22', 'user')");
        EasyDatabaseInit init = new EasyDatabaseInit(db);
        init.init();
        assertEquals(0, db.getJdbcTemplate().queryForObject(
                "SELECT allow_legacy_rsa_host_key + jump_allow_legacy_rsa_host_key FROM easy_host", Integer.class));
        db.update("UPDATE easy_host SET jump_allow_legacy_rsa_host_key=1");
        init.init();
        assertEquals(1, db.getJdbcTemplate().queryForObject(
                "SELECT jump_allow_legacy_rsa_host_key FROM easy_host", Integer.class));
    }

    @Test
    void initAddsOperatorAndBackfillsLegacyBackupTasks() {
        SQLiteDataSource dataSource = new SQLiteDataSource();
        dataSource.setUrl("jdbc:sqlite:" + tempDir.resolve("setting.db"));
        DBManager dbManager = new DBManager();
        dbManager.setDataSource(dataSource);
        dbManager.update("CREATE TABLE easy_backup_task (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "host_ip TEXT," +
                "host_port TEXT," +
                "host_username TEXT," +
                "backup_time TEXT)");
        dbManager.updateWithParams(
                "INSERT INTO easy_backup_task(host_ip, host_port, host_username, backup_time) VALUES (?,?,?,?)",
                "127.0.0.1", "22", "root", "1");

        EasyDatabaseInit databaseInit = new EasyDatabaseInit(dbManager);
        databaseInit.init();

        String operator = dbManager.getJdbcTemplate().queryForObject(
                "SELECT operator_username FROM easy_backup_task WHERE id=1", String.class);
        assertEquals(LocalUserResolver.resolve("unknown"), operator);

        dbManager.updateWithParams("UPDATE easy_backup_task SET operator_username=? WHERE id=1", "another-user");
        databaseInit.init();
        operator = dbManager.getJdbcTemplate().queryForObject(
                "SELECT operator_username FROM easy_backup_task WHERE id=1", String.class);
        assertEquals("another-user", operator);
    }
}
