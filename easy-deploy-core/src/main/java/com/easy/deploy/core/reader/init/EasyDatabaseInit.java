package com.easy.deploy.core.reader.init;

import com.easy.deploy.core.i18n.Messages;

import com.easy.deploy.core.reader.manager.db.DBManager;
import com.easy.deploy.core.util.LocalUserResolver;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * 数据库初始化
 * 应用启动时自动创建必要的表结构
 */
@Component
public class EasyDatabaseInit {

    private static final Logger log = LoggerFactory.getLogger(EasyDatabaseInit.class);

    private final DBManager dbManager;

    public EasyDatabaseInit(DBManager dbManager) {
        this.dbManager = dbManager;
    }

    @PostConstruct
    public void init() {
        try {
            createTables();
            log.info(Messages.log("data.db.log.initDone"));
        } catch (SQLException e) {
            log.error(Messages.log("data.db.log.initFailed"), e);
            throw new RuntimeException(Messages.get("data.db.initFailed"), e);
        }
    }

    private void createTables() throws SQLException {
        // 创建仓库配置表
        dbManager.update("CREATE TABLE IF NOT EXISTS easy_repo (" +
            "id INTEGER PRIMARY KEY AUTOINCREMENT," +
            "repo TEXT NOT NULL," +
            "type TEXT NOT NULL," +
            "local_repo_root TEXT," +
            "username TEXT," +
            "password TEXT" +
            ")");

        // 创建主机配置表
        dbManager.update("CREATE TABLE IF NOT EXISTS easy_host (" +
            "id INTEGER PRIMARY KEY AUTOINCREMENT," +
            "env TEXT NOT NULL," +
            "ip TEXT NOT NULL," +
            "port TEXT NOT NULL," +
            "display_name TEXT," +
            "username TEXT," +
            "password TEXT," +
            "server_base_dir TEXT," +
            "backup_dir TEXT" +
            ")");

        dbManager.update("CREATE TABLE IF NOT EXISTS easy_host_env (" +
            "env TEXT PRIMARY KEY" +
            ")");
        dbManager.update("INSERT OR IGNORE INTO easy_host_env(env) SELECT DISTINCT env FROM easy_host");

        // 创建当前环境配置表
        dbManager.update("CREATE TABLE IF NOT EXISTS easy_current_env (" +
            "id INTEGER PRIMARY KEY AUTOINCREMENT," +
            "current_env TEXT," +
            "env_type TEXT NOT NULL" +
            ")");

        // 创建备份任务表
        dbManager.update("CREATE TABLE IF NOT EXISTS easy_backup_task (" +
            "id INTEGER PRIMARY KEY AUTOINCREMENT," +
            "host_ip TEXT," +
            "host_port TEXT," +
            "host_username TEXT," +
            "operator_username TEXT," +
            "backup_time TEXT" +
            ")");

        // 创建备份文件列表表
        dbManager.update("CREATE TABLE IF NOT EXISTS easy_backup_file_list (" +
            "id INTEGER PRIMARY KEY AUTOINCREMENT," +
            "abs_source_path TEXT," +
            "abs_backup_path TEXT," +
            "task_id TEXT," +
            "backup_time TEXT" +
            ")");

        // 兼容旧库的列升级（幂等）
        ensureColumn("easy_backup_task", "operator_username", "TEXT");
        dbManager.updateWithParams(
                "UPDATE easy_backup_task SET operator_username=? WHERE operator_username IS NULL OR TRIM(operator_username)=''",
                LocalUserResolver.resolve("unknown"));
        ensureColumn("easy_backup_file_list", "task_id", "TEXT");
        // 备份时远端本不存在的文件（回滚时应删除而非还原）
        ensureColumn("easy_backup_file_list", "is_new", "INTEGER DEFAULT 0");
        // SSH 认证方式与私钥配置
        ensureColumn("easy_host", "auth_type", "TEXT DEFAULT 'password'");
        ensureColumn("easy_host", "private_key_path", "TEXT");
        ensureColumn("easy_host", "passphrase", "TEXT");
        // 部署通道与跳板（堡垒机）/agent 配置
        ensureColumn("easy_host", "channel_type", "TEXT DEFAULT 'sftp'");
        ensureColumn("easy_host", "allow_legacy_rsa_host_key", "INTEGER NOT NULL DEFAULT 0");
        ensureColumn("easy_host", "jump_allow_legacy_rsa_host_key", "INTEGER NOT NULL DEFAULT 0");
        ensureColumn("easy_host", "jump_host", "TEXT");
        ensureColumn("easy_host", "jump_port", "TEXT");
        ensureColumn("easy_host", "jump_username", "TEXT");
        ensureColumn("easy_host", "jump_auth_type", "TEXT");
        ensureColumn("easy_host", "jump_password", "TEXT");
        ensureColumn("easy_host", "jump_private_key_path", "TEXT");
        ensureColumn("easy_host", "jump_passphrase", "TEXT");
        ensureColumn("easy_host", "agent_relay_url", "TEXT");
        ensureColumn("easy_host", "agent_id", "TEXT");
        ensureColumn("easy_host", "agent_token", "TEXT");

        // 创建仓库凭证表
        dbManager.update("CREATE TABLE IF NOT EXISTS easy_repo_credential (" +
            "id INTEGER PRIMARY KEY AUTOINCREMENT," +
            "repo_type TEXT NOT NULL CHECK (repo_type IN ('git', 'svn'))," +
            "username TEXT NOT NULL," +
            "password TEXT NOT NULL," +
            "description TEXT," +
            "created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP," +
            "updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP" +
            ")");

        // 创建索引以提高查询性能
        dbManager.update("CREATE INDEX IF NOT EXISTS idx_repo_type ON easy_repo_credential(repo_type)");
        dbManager.update("CREATE INDEX IF NOT EXISTS idx_username ON easy_repo_credential(username)");

        // 创建主机钩子配置表（部署前置/后置钩子、增量同步开关，独立于easy_host表，兼容旧库）
        dbManager.update("CREATE TABLE IF NOT EXISTS easy_host_hook (" +
            "id INTEGER PRIMARY KEY AUTOINCREMENT," +
            "host_id INTEGER NOT NULL," +
            "pre_hook TEXT," +
            "post_hook TEXT," +
            "hook_timeout_seconds INTEGER DEFAULT 120," +
            "incremental_sync_enabled INTEGER DEFAULT 1" +
            ")");
        dbManager.update("CREATE UNIQUE INDEX IF NOT EXISTS idx_host_hook_host_id ON easy_host_hook(host_id)");

        log.debug(Messages.log("data.db.log.schemaDone"));
    }

    /**
     * 检查并添加列（如果不存在），幂等
     */
    private void ensureColumn(String table, String column, String definition) {
        try {
            java.util.List<java.util.Map<String, Object>> columns =
                    dbManager.query("PRAGMA table_info(" + table + ")", new Object[]{});
            boolean exists = false;
            for (java.util.Map<String, Object> col : columns) {
                if (column.equals(col.get("name"))) {
                    exists = true;
                    break;
                }
            }
            if (!exists) {
                dbManager.update("ALTER TABLE " + table + " ADD COLUMN " + column + " " + definition);
                log.info(Messages.log("data.db.log.columnAdded"), table, column);
            }
        } catch (Exception e) {
            log.error(Messages.log("data.db.log.columnError"), table, column, e.getMessage());
        }
    }

}
