package com.easy.deploy.core.reader.manager.db;

import com.easy.deploy.core.i18n.Messages;

import com.easy.deploy.core.reader.beans.config.EasyHostHookConfig;
import org.springframework.stereotype.Repository;

/**
 * 主机钩子配置数据访问对象
 * 操作 easy_host_hook 表，遵循 HostDAO 的参数化查询模式
 */
@Repository
public class HostHookDAO extends BaseDAO {

    private static HostHookDAO INSTANCE;

    /**
     * @deprecated 使用Spring依赖注入代替
     */
    @Deprecated
    public static HostHookDAO getInstance() {
        if (INSTANCE == null) {
            // 尝试从Spring上下文获取实例
            try {
                INSTANCE = com.easy.deploy.util.SpringContextUtil.getBean(HostHookDAO.class);
            } catch (Exception e) {
                throw new RuntimeException(Messages.get("data.dao.noHostHookDao"), e);
            }
        }
        return INSTANCE;
    }

    public HostHookDAO() {
        INSTANCE = this;
    }

    /**
     * 根据主机ID查询钩子配置，未配置返回null
     */
    public EasyHostHookConfig findByHostId(int hostId) {
        String sql = "SELECT id, host_id, pre_hook, post_hook, hook_timeout_seconds, incremental_sync_enabled " +
                     "FROM easy_host_hook WHERE host_id = ?";
        return queryOne(sql, rs -> {
            try {
                EasyHostHookConfig config = new EasyHostHookConfig();
                config.setId(rs.getInt("id"));
                config.setHostId(rs.getInt("host_id"));
                config.setPreHook(rs.getString("pre_hook"));
                config.setPostHook(rs.getString("post_hook"));
                int timeout = rs.getInt("hook_timeout_seconds");
                config.setHookTimeoutSeconds(timeout > 0 ? timeout : EasyHostHookConfig.DEFAULT_TIMEOUT_SECONDS);
                // SQLite中以1/0存储开关，默认开启
                config.setIncrementalSyncEnabled(rs.getInt("incremental_sync_enabled") != 0);
                return config;
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }, hostId);
    }

    /**
     * 保存或更新主机的钩子配置（按host_id存在则更新，否则插入）
     */
    public void saveOrUpdate(EasyHostHookConfig config) {
        EasyHostHookConfig existing = findByHostId(config.getHostId());
        int timeout = config.getHookTimeoutSeconds() > 0
                ? config.getHookTimeoutSeconds() : EasyHostHookConfig.DEFAULT_TIMEOUT_SECONDS;
        int incrementalEnabled = config.isIncrementalSyncEnabled() ? 1 : 0;
        if (existing == null) {
            String sql = "INSERT INTO easy_host_hook(host_id, pre_hook, post_hook, hook_timeout_seconds, incremental_sync_enabled) " +
                         "VALUES(?, ?, ?, ?, ?)";
            executeUpdate(sql, config.getHostId(), config.getPreHook(), config.getPostHook(), timeout, incrementalEnabled);
        } else {
            String sql = "UPDATE easy_host_hook SET pre_hook=?, post_hook=?, hook_timeout_seconds=?, incremental_sync_enabled=? " +
                         "WHERE host_id=?";
            executeUpdate(sql, config.getPreHook(), config.getPostHook(), timeout, incrementalEnabled, config.getHostId());
        }
    }

    /**
     * 根据主机ID删除钩子配置
     */
    public void deleteByHostId(int hostId) {
        String sql = "DELETE FROM easy_host_hook WHERE host_id=?";
        executeUpdate(sql, hostId);
    }
}
