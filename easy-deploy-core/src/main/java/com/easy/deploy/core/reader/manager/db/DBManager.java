package com.easy.deploy.core.reader.manager.db;

import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.core.reader.security.CredentialCipher;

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
     * 日志脱敏：密文形态的参数（v2:/v3:前缀）不落日志
     */
    private static Object[] maskParams(Object... params) {
        if (params == null) {
            return null;
        }
        Object[] masked = params.clone();
        for (int i = 0; i < masked.length; i++) {
            if (masked[i] instanceof String s
                    && (s.startsWith(CredentialCipher.V2_PREFIX) || s.startsWith(CredentialCipher.V3_PREFIX))) {
                masked[i] = "******";
            }
        }
        return masked;
    }

    /**
     * 执行更新操作（带参数）- Spring环境
     */
    public int updateWithParams(String sql, Object... params) {
        log.info(Messages.log("data.sql.log.update"), sql, maskParams(params));
        try {
            int result;
            if (params.length > 0) {
                result = jdbcTemplate.update(sql, params);
            } else {
                result = jdbcTemplate.update(sql);
            }
            log.info(Messages.log("data.sql.log.updateDone"), result);
            return result;
        } catch (Exception e) {
            log.error(Messages.log("data.sql.log.updateFailed"), sql, maskParams(params), e.getMessage(), e);
            throw e;
        }
    }

    /**
     * 执行更新操作 - Spring环境
     */
    public int update(String sql) {
        log.info(Messages.log("data.sql.log.updateNoParams"), sql);
        try {
            int result = jdbcTemplate.update(sql);
            log.info(Messages.log("data.sql.log.updateDone"), result);
            return result;
        } catch (Exception e) {
            log.error(Messages.log("data.sql.log.updateFailedNoParams"), sql, e.getMessage(), e);
            throw e;
        }
    }

    /**
     * 插入数据并返回指定字段值 - Spring环境
     */
    public String insertAndReturnSpecifyField(String sql, Object... params) {
        log.info(Messages.log("data.sql.log.insertReturning"), sql, maskParams(params));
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

                    log.info(Messages.log("data.sql.log.insertCompat"), insertSql);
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
                    log.info(Messages.log("data.sql.log.insertSqlite"), sql);
                    if (params.length > 0) {
                        jdbcTemplate.update(sql, params);
                    } else {
                        jdbcTemplate.update(sql);
                    }
                    result = jdbcTemplate.queryForObject("SELECT last_insert_rowid()", String.class);
                }
            } else {
                // 对于其他数据库，使用原始方法
                log.info(Messages.log("data.sql.log.insertOther"), sql);
                if (params.length > 0) {
                    result = jdbcTemplate.queryForObject(sql, String.class, params);
                } else {
                    result = jdbcTemplate.queryForObject(sql, String.class);
                }
            }
            log.info(Messages.log("data.sql.log.insertReturningDone"), result);
            return result;
        } catch (EmptyResultDataAccessException e) {
            log.info(Messages.log("data.sql.log.noResult"), e.getMessage());
            return null;
        } catch (Exception e) {
            log.error(Messages.log("data.sql.log.insertReturningFailed"), sql, maskParams(params), e.getMessage(), e);
            throw e;
        }
    }

    /**
     * 执行查询操作 - Spring环境
     */
    public List<Map<String, Object>> query(String sql, Object... params) {
        log.info(Messages.log("data.sql.log.query"), sql, maskParams(params));
        try {
            List<Map<String, Object>> result;
            if (params.length > 0) {
                result = jdbcTemplate.queryForList(sql, params);
            } else {
                result = jdbcTemplate.queryForList(sql);
            }
            log.info(Messages.log("data.sql.log.queryDone"), result.size());
            return result;
        } catch (Exception e) {
            log.error(Messages.log("data.sql.log.queryFailed"), sql, maskParams(params), e.getMessage(), e);
            throw e;
        }
    }

    /**
     * 执行查询操作并返回ResultSet - 保持向后兼容
     */
    public SqlRowSet query(String sql) throws SQLException {
        log.info(Messages.log("data.sql.log.queryRowSet"), sql);
        try {
            SqlRowSet result = jdbcTemplate.queryForRowSet(sql);
            log.info(Messages.log("data.sql.log.queryRowSetDone"));
            return result;
        } catch (Exception e) {
            log.error(Messages.log("data.sql.log.queryFailedNoParams"), sql, e.getMessage(), e);
            throw new SQLException(Messages.get("data.sql.queryFailed", e.getMessage()), e);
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