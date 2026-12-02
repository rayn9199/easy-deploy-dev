package com.easy.deploy.core.reader.manager.db;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.rowset.SqlRowSet;
import org.springframework.stereotype.Repository;

import javax.sql.DataSource;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;

/**
 * 数据库管理类
 * 使用Spring JdbcTemplate进行数据库操作
 */
@Repository
public class DBManager {

    private static final Logger log = LoggerFactory.getLogger(DBManager.class);
    private JdbcTemplate jdbcTemplate;

    public DBManager() {
    }

    @Autowired
    public void setDataSource(DataSource dataSource) {
        this.jdbcTemplate = new JdbcTemplate(dataSource);
    }


    /**
     * 执行更新操作（带参数）- Spring环境
     */
    public int updateWithParams(String sql, Object... params) {
        log.info("执行SQL更新操作: {}, 参数: {}", sql, params);
        try {
            int result;
            if (params.length > 0) {
                result = jdbcTemplate.update(sql, params);
            } else {
                result = jdbcTemplate.update(sql);
            }
            log.info("SQL更新操作完成，影响行数: {}", result);
            return result;
        } catch (Exception e) {
            log.error("SQL更新操作失败: {}, 参数: {}, 错误: {}", sql, params, e.getMessage(), e);
            throw e;
        }
    }

    /**
     * 执行更新操作 - Spring环境
     */
    public int update(String sql) {
        log.info("执行SQL更新操作: {}", sql);
        try {
            int result = jdbcTemplate.update(sql);
            log.info("SQL更新操作完成，影响行数: {}", result);
            return result;
        } catch (Exception e) {
            log.error("SQL更新操作失败: {}, 错误: {}", sql, e.getMessage(), e);
            throw e;
        }
    }

    /**
     * 插入数据并返回指定字段值 - Spring环境
     */
    public String insertAndReturnSpecifyField(String sql, Object... params) {
        log.info("执行SQL插入并返回字段操作: {}, 参数: {}", sql, params);
        try {
            String result;
            // 检查是否是SQLite数据库，如果是，则使用last_insert_rowid()获取最后插入的ID
            if (isSQLite()) {
                // 对于SQLite，需要拆分SQL语句
                if (sql.toLowerCase().contains("returning")) {
                    // 如果SQL包含returning子句，需要替换为SQLite兼容的语法
                    String insertSql = sql.substring(0, sql.toLowerCase().indexOf("returning")).trim();
                    if (insertSql.endsWith(";")) {
                        insertSql = insertSql.substring(0, insertSql.length() - 1);
                    }

                    log.info("执行SQLite兼容插入操作: {}", insertSql);
                    // 执行插入
                    if (params.length > 0) {
                        jdbcTemplate.update(insertSql, params);
                    } else {
                        jdbcTemplate.update(insertSql);
                    }

                    // 查询最后插入的ID
                    result = jdbcTemplate.queryForObject("SELECT last_insert_rowid()", String.class);
                } else {
                    // 如果没有returning子句，先执行插入再获取ID
                    log.info("执行SQLite插入操作: {}", sql);
                    if (params.length > 0) {
                        jdbcTemplate.update(sql, params);
                    } else {
                        jdbcTemplate.update(sql);
                    }
                    result = jdbcTemplate.queryForObject("SELECT last_insert_rowid()", String.class);
                }
            } else {
                // 对于其他数据库，使用原始方法
                log.info("执行其他数据库插入操作: {}", sql);
                if (params.length > 0) {
                    result = jdbcTemplate.queryForObject(sql, String.class, params);
                } else {
                    result = jdbcTemplate.queryForObject(sql, String.class);
                }
            }
            log.info("SQL插入并返回字段操作完成，返回值: {}", result);
            return result;
        } catch (EmptyResultDataAccessException e) {
            log.info("SQL查询未返回结果: {}", e.getMessage());
            return null;
        } catch (Exception e) {
            log.error("SQL插入并返回字段操作失败: {}, 参数: {}, 错误: {}", sql, params, e.getMessage(), e);
            throw e;
        }
    }

    /**
     * 执行查询操作 - Spring环境
     */
    public List<Map<String, Object>> query(String sql, Object... params) {
        log.info("执行SQL查询操作: {}, 参数: {}", sql, params);
        try {
            List<Map<String, Object>> result;
            if (params.length > 0) {
                result = jdbcTemplate.queryForList(sql, params);
            } else {
                result = jdbcTemplate.queryForList(sql);
            }
            log.info("SQL查询操作完成，返回记录数: {}", result.size());
            return result;
        } catch (Exception e) {
            log.error("SQL查询操作失败: {}, 参数: {}, 错误: {}", sql, params, e.getMessage(), e);
            throw e;
        }
    }

    /**
     * 执行查询操作并返回ResultSet - 保持向后兼容
     */
    public SqlRowSet query(String sql) throws SQLException {
        log.info("执行SQL查询操作并返回ResultSet: {}", sql);
        try {
            SqlRowSet result = jdbcTemplate.queryForRowSet(sql);
            log.info("SQL查询操作完成，返回ResultSet");
            return result;
        } catch (Exception e) {
            log.error("SQL查询操作失败: {}, 错误: {}", sql, e.getMessage(), e);
            throw new SQLException("SQL查询操作失败: " + e.getMessage(), e);
        }
    }


    /**
     * 检查是否是SQLite数据库
     */
    private boolean isSQLite() {
        if (jdbcTemplate != null) {
            try {
                // 尝试获取数据库元数据来判断数据库类型
                return jdbcTemplate.getDataSource().getConnection()
                        .getMetaData().getURL().toLowerCase().contains("sqlite");
            } catch (Exception e) {
                // 如果无法获取数据库类型，默认认为不是SQLite
                return false;
            }
        }
        return false;
    }

    public JdbcTemplate getJdbcTemplate() {
        return jdbcTemplate;
    }
}