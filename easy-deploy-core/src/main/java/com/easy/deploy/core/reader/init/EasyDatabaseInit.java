package com.easy.deploy.core.reader.init;

import com.easy.deploy.core.reader.manager.db.DBManager;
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
            log.info("数据库初始化完成");
        } catch (SQLException e) {
            log.error("数据库初始化失败", e);
            throw new RuntimeException("数据库初始化失败", e);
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

        // 检查并添加task_id列（如果不存在）
        try {
            // 检查列是否存在
            String checkColumnSql = "PRAGMA table_info(easy_backup_file_list)";
            java.util.List<java.util.Map<String, Object>> columns = dbManager.query(checkColumnSql, new Object[]{});
            boolean task_id_exists = false;
            for (java.util.Map<String, Object> column : columns) {
                if ("task_id".equals(column.get("name"))) {
                    task_id_exists = true;
                    break;
                }
            }

            if (!task_id_exists) {
                dbManager.update("ALTER TABLE easy_backup_file_list ADD COLUMN task_id TEXT");
                log.info("已添加task_id列到easy_backup_file_list表");
            } else {
                log.debug("task_id列已存在于easy_backup_file_list表中");
            }
        } catch (Exception e) {
            log.error("检查或添加task_id列时出错", e);
        }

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

        log.debug("数据库表结构创建/验证完成");
    }

}
