package com.easy.deploy.core.reader.manager.db;

import com.easy.deploy.core.i18n.Messages;

import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.easy.deploy.core.reader.beans.config.MultiEnvHostServerConfig;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.HashMap;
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
        Map<String, MultiEnvHostServerConfig> result = new HashMap<>();
        String sql = "SELECT id, env, ip, port, display_name, username, password, " +
                     "server_base_dir, backup_dir FROM easy_host";

        List<HostServerConfig> hosts = queryList(sql, rs -> {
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
                return config;
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });

        for (HostServerConfig host : hosts) {
            String env = host.getEnv();
            MultiEnvHostServerConfig multiEnv = result.computeIfAbsent(env, k -> {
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
        String sql = "SELECT id, env, ip, port, display_name, username, password, " +
                     "server_base_dir, backup_dir FROM easy_host WHERE env = ?";
        return queryList(sql, rs -> {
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
                if (baseDir != null) {
                    baseDir = baseDir.replace("${hostUser}", userName != null ? userName : "");
                }
                if (backupDir != null) {
                    backupDir = backupDir.replace("${hostUser}", userName != null ? userName : "");
                }
                config.setBaseDir(baseDir);
                config.setBackupDir(backupDir);
                return config;
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }, env);
    }

    /**
     * 新增主机
     */
    public void insert(String env, String hostname, String ip, int port,
                       String username, String password, String baseDir, String backupDir) {
        String sql = "INSERT INTO easy_host(env, ip, port, display_name, username, " +
                     "password, server_base_dir, backup_dir) VALUES(?, ?, ?, ?, ?, ?, ?, ?)";
        executeUpdate(sql, env, ip, String.valueOf(port), hostname, username, password, baseDir, backupDir);
    }

    /**
     * 更新主机
     */
    public void update(int id, String env, String hostname, String ip, int port,
                       String username, String password, String baseDir, String backupDir) {
        String sql = "UPDATE easy_host SET env=?, ip=?, port=?, display_name=?, " +
                     "username=?, password=?, server_base_dir=?, backup_dir=? WHERE id=?";
        executeUpdate(sql, env, ip, String.valueOf(port), hostname, username, password, baseDir, backupDir, id);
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
