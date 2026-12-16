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
