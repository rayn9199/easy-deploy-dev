package com.easy.deploy.core.reader.manager.db;

import com.easy.deploy.core.i18n.Messages;

import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.easy.deploy.core.reader.beans.config.MultiEnvHostServerConfig;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 主机配置数据访问对象
 *
 * 优化点：
 * 1. 参数化查询防止SQL注入
 * 2. 统一的CRUD操作
 * 3. Spring Bean管理
 */
@Repository
public class HostDAO extends BaseDAO {

    /** 全部列名（SELECT 与 mapRow 保持一致） */
    private static final String COLUMNS = "id, env, ip, port, display_name, username, password, " +
            "server_base_dir, backup_dir, auth_type, private_key_path, passphrase, channel_type, " +
            "jump_host, jump_port, jump_username, jump_auth_type, jump_password, " +
            "jump_private_key_path, jump_passphrase, agent_relay_url, agent_id, agent_token";

    private static HostDAO INSTANCE;

    /**
     * @deprecated 使用Spring依赖注入代替
     */
    @Deprecated
    public static HostDAO getInstance() {
        if (INSTANCE == null) {
            // 尝试从Spring上下文获取实例
            try {
                INSTANCE = com.easy.deploy.util.SpringContextUtil.getBean(HostDAO.class);
            } catch (Exception e) {
                throw new RuntimeException(Messages.get("data.dao.noHostDao"), e);
            }
        }
        return INSTANCE;
    }

    public HostDAO() {
        INSTANCE = this;
    }

    /**
     * 查询所有主机，按环境分组
     */
    public Map<String, MultiEnvHostServerConfig> findAllGroupByEnv() {
        Map<String, MultiEnvHostServerConfig> result = new LinkedHashMap<>();
        List<String> environments = queryList("SELECT env FROM easy_host_env ORDER BY env COLLATE NOCASE", rs -> {
            try {
                return rs.getString("env");
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        for (String env : environments) {
            MultiEnvHostServerConfig multiEnv = new MultiEnvHostServerConfig();
            multiEnv.setEnv(env);
            multiEnv.setHostServerConfigList(new ArrayList<>());
            result.put(env, multiEnv);
        }

        String sql = "SELECT " + COLUMNS + " FROM easy_host ORDER BY env COLLATE NOCASE, id";
        List<HostServerConfig> hosts = queryList(sql, HostDAO::mapRow);
        for (HostServerConfig host : hosts) {
            MultiEnvHostServerConfig multiEnv = result.computeIfAbsent(host.getEnv(), k -> {
                MultiEnvHostServerConfig m = new MultiEnvHostServerConfig();
                m.setEnv(k);
                m.setHostServerConfigList(new ArrayList<>());
                return m;
            });
            multiEnv.getHostServerConfigList().add(host);
        }
        return result;
    }

    /**
     * 按环境查询主机列表
     */
    public List<HostServerConfig> findByEnv(String env) {
        String sql = "SELECT " + COLUMNS + " FROM easy_host WHERE env = ?";
        return queryList(sql, HostDAO::mapRow, env);
    }

    private static HostServerConfig mapRow(java.sql.ResultSet rs) {
        try {
            HostServerConfig config = new HostServerConfig();
            config.setId(rs.getInt("id"));
            config.setEnv(rs.getString("env"));
            config.setIp(rs.getString("ip"));
            config.setPort(rs.getString("port"));
            config.setDisplayName(rs.getString("display_name"));
            String userName = rs.getString("username");
            config.setUsername(userName);
            config.setPassword(rs.getString("password"));
            String baseDir = rs.getString("server_base_dir");
            String backupDir = rs.getString("backup_dir");
            // 替换变量
            if (baseDir != null) {
                baseDir = baseDir.replace("${hostUser}", userName != null ? userName : "");
            }
            if (backupDir != null) {
                backupDir = backupDir.replace("${hostUser}", userName != null ? userName : "");
            }
            config.setBaseDir(baseDir);
            config.setBackupDir(backupDir);
            config.setAuthType(rs.getString("auth_type"));
            config.setPrivateKeyPath(rs.getString("private_key_path"));
            config.setPassphrase(rs.getString("passphrase"));
            config.setChannelType(rs.getString("channel_type"));
            config.setJumpHost(rs.getString("jump_host"));
            config.setJumpPort(rs.getString("jump_port"));
            config.setJumpUsername(rs.getString("jump_username"));
            config.setJumpAuthType(rs.getString("jump_auth_type"));
            config.setJumpPassword(rs.getString("jump_password"));
            config.setJumpPrivateKeyPath(rs.getString("jump_private_key_path"));
            config.setJumpPassphrase(rs.getString("jump_passphrase"));
            config.setAgentRelayUrl(rs.getString("agent_relay_url"));
            config.setAgentId(rs.getString("agent_id"));
            config.setAgentToken(rs.getString("agent_token"));
            return config;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    /**
     * 新增主机
     */
    public int insert(HostServerConfig config) {
        ensureEnv(config.getEnv());
        String sql = "INSERT INTO easy_host(env, ip, port, display_name, username, " +
                     "password, server_base_dir, backup_dir, auth_type, private_key_path, passphrase, " +
                     "channel_type, jump_host, jump_port, jump_username, jump_auth_type, jump_password, " +
                     "jump_private_key_path, jump_passphrase, agent_relay_url, agent_id, agent_token) " +
                     "VALUES(?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
        return (int) insertAndGetId(sql, config.getEnv(), config.getIp(), config.getPort(), config.getDisplayName(),
                config.getUsername(), config.getPassword(), config.getBaseDir(), config.getBackupDir(),
                config.getAuthType(), config.getPrivateKeyPath(), config.getPassphrase(),
                config.getChannelType(), config.getJumpHost(), config.getJumpPort(), config.getJumpUsername(),
                config.getJumpAuthType(), config.getJumpPassword(), config.getJumpPrivateKeyPath(),
                config.getJumpPassphrase(), config.getAgentRelayUrl(), config.getAgentId(),
                config.getAgentToken());
    }

    public void ensureEnv(String env) {
        executeUpdate("INSERT OR IGNORE INTO easy_host_env(env) VALUES(?)", env);
    }

    public void deleteEnv(String env) {
        try (java.sql.Connection conn = getConnection()) {
            conn.setAutoCommit(false);
            try {
                executeUpdate(conn, "DELETE FROM easy_host_hook WHERE host_id IN (SELECT id FROM easy_host WHERE env=?)", env);
                executeUpdate(conn, "DELETE FROM easy_host WHERE env=?", env);
                executeUpdate(conn, "DELETE FROM easy_host_env WHERE env=?", env);
                conn.commit();
            } catch (Exception e) {
                conn.rollback();
                throw e;
            } finally {
                conn.setAutoCommit(true);
            }
        } catch (Exception e) {
            throw new RuntimeException(Messages.get("data.dao.updateFailed", "delete environment"), e);
        }
    }

    private void executeUpdate(java.sql.Connection conn, String sql, Object... params) throws java.sql.SQLException {
        try (java.sql.PreparedStatement ps = conn.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                ps.setObject(i + 1, params[i]);
            }
            ps.executeUpdate();
        }
    }

    /**
     * 更新主机
     */
    public void update(HostServerConfig config) {
        ensureEnv(config.getEnv());
        String sql = "UPDATE easy_host SET env=?, ip=?, port=?, display_name=?, " +
                     "username=?, password=?, server_base_dir=?, backup_dir=?, " +
                     "auth_type=?, private_key_path=?, passphrase=?, channel_type=?, " +
                     "jump_host=?, jump_port=?, jump_username=?, jump_auth_type=?, jump_password=?, " +
                     "jump_private_key_path=?, jump_passphrase=?, agent_relay_url=?, agent_id=?, agent_token=? " +
                     "WHERE id=?";
        executeUpdate(sql, config.getEnv(), config.getIp(), config.getPort(), config.getDisplayName(),
                config.getUsername(), config.getPassword(), config.getBaseDir(), config.getBackupDir(),
                config.getAuthType(), config.getPrivateKeyPath(), config.getPassphrase(),
                config.getChannelType(), config.getJumpHost(), config.getJumpPort(), config.getJumpUsername(),
                config.getJumpAuthType(), config.getJumpPassword(), config.getJumpPrivateKeyPath(),
                config.getJumpPassphrase(), config.getAgentRelayUrl(), config.getAgentId(),
                config.getAgentToken(), config.getId());
    }

    /**
     * 删除主机
     */
    public void delete(String env, String ip, String username) {
        String sql = "DELETE FROM easy_host WHERE env=? AND ip=? AND username=?";
        executeUpdate(sql, env, ip, username);
    }

    /**
     * 根据ID删除主机
     */
    public void deleteById(int id) {
        String sql = "DELETE FROM easy_host WHERE id=?";
        executeUpdate(sql, id);
    }

    /**
     * 根据环境+IP+用户名查询主机ID（取最新一条），用于新增主机后回查ID
     */
    public Integer findIdByEnvIpUsername(String env, String ip, String username) {
        String sql = "SELECT id FROM easy_host WHERE env=? AND ip=? AND username=? ORDER BY id DESC LIMIT 1";
        return queryInt(sql, env, ip, username);
    }
}
