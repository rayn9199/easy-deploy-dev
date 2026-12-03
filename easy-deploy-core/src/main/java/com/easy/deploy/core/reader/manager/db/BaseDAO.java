package com.easy.deploy.core.reader.manager.db;

import com.easy.deploy.core.i18n.Messages;

import org.springframework.beans.factory.annotation.Autowired;

import javax.sql.DataSource;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * 数据库操作基类
 *
 * 优化点：
 * 1. 使用PreparedStatement防止SQL注入
 * 2. 统一资源管理，使用try-with-resources
 * 3. 提供泛型查询方法，减少重复代码
 * 4. 连接统一走Spring管理的DataSource，避免硬编码相对路径导致在新工作目录下静默创建空库
 */
public class BaseDAO {

    private DataSource dataSource;

    @Autowired
    public void setDataSource(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    /**
     * 获取数据库连接
     */
    protected Connection getConnection() throws SQLException {
        return dataSource.getConnection();
    }

    /**
     * 通用查询方法 - 返回列表
     * @param sql 参数化SQL（使用?占位符）
     * @param mapper ResultSet到实体的映射函数
     * @param params SQL参数
     */
    protected <T> List<T> queryList(String sql, Function<ResultSet, T> mapper, Object... params) {
        List<T> result = new ArrayList<>();
        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            setParameters(ps, params);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    T item = mapper.apply(rs);
                    if (item != null) {
                        result.add(item);
                    }
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException(Messages.get("data.dao.queryFailed", sql), e);
        }
        return result;
    }

    /**
     * 查询单条记录
     */
    protected <T> T queryOne(String sql, Function<ResultSet, T> mapper, Object... params) {
        List<T> list = queryList(sql, mapper, params);
        return list.isEmpty() ? null : list.get(0);
    }

    /**
     * 查询单个字符串值
     */
    protected String queryScalar(String sql, Object... params) {
        return queryOne(sql, rs -> {
            try {
                return rs.getString(1);
            } catch (SQLException e) {
                return null;
            }
        }, params);
    }

    /**
     * 查询单个整数值
     */
    protected Integer queryInt(String sql, Object... params) {
        return queryOne(sql, rs -> {
            try {
                return rs.getInt(1);
            } catch (SQLException e) {
                return null;
            }
        }, params);
    }

    /**
     * 执行更新操作（INSERT/UPDATE/DELETE）
     */
    protected int executeUpdate(String sql, Object... params) {
        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            setParameters(ps, params);
            return ps.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException(Messages.get("data.dao.updateFailed", sql), e);
        }
    }

    /**
     * 插入并返回自增ID
     */
    protected long insertAndGetId(String sql, Object... params) {
        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            setParameters(ps, params);
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                if (rs.next()) {
                    return rs.getLong(1);
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException(Messages.get("data.dao.insertFailed", sql), e);
        }
        return -1;
    }

    /**
     * 检查记录是否存在
     */
    protected boolean exists(String sql, Object... params) {
        Integer count = queryInt(sql, params);
        return count != null && count > 0;
    }

    /**
     * 设置PreparedStatement参数
     */
    private void setParameters(PreparedStatement ps, Object... params) throws SQLException {
        if (params == null) return;
        for (int i = 0; i < params.length; i++) {
            ps.setObject(i + 1, params[i]);
        }
    }
}
