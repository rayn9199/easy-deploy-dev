package com.easy.deploy.core.reader.manager.db;

import com.easy.deploy.core.i18n.Messages;

import com.easy.deploy.core.reader.beans.config.MultiRepositoryConfig;
import com.easy.deploy.core.reader.beans.config.RepositoryConfig;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * 仓库配置数据访问对象
 *
 * 优化点：
 * 1. 使用Spring管理的DBManager进行数据库操作
 * 2. 参数化查询防止SQL注入
 * 3. 统一的CRUD操作
 * 4. Spring Bean管理
 */
@Repository
public class RepoDAO {

    private static RepoDAO INSTANCE;

    @Autowired
    private DBManager dbManager;

    /**
     * @deprecated 使用Spring依赖注入代替
     */
    @Deprecated
    public static RepoDAO getInstance() {
        if (INSTANCE == null) {
            // 尝试从Spring上下文获取实例
            try {
                INSTANCE = com.easy.deploy.util.SpringContextUtil.getBean(RepoDAO.class);
            } catch (Exception e) {
                throw new RuntimeException(Messages.get("data.dao.noRepoDao"), e);
            }
        }
        return INSTANCE;
    }

    public RepoDAO() {
        INSTANCE = this;
    }

    /**
     * 查询所有仓库配置
     */
    public Map<String, MultiRepositoryConfig> findAll() {
        Map<String, MultiRepositoryConfig> result = new HashMap<>();
        String sql = "SELECT repo, type, local_repo_root, username, password FROM easy_repo";

        List<Map<String, Object>> rows = dbManager.query(sql, new Object[]{});
        for (Map<String, Object> row : rows) {
            MultiRepositoryConfig config = new MultiRepositoryConfig();
            config.setRepo(getStringValue(row, "repo"));
            config.setType(getStringValue(row, "type"));
            RepositoryConfig repoConfig = new RepositoryConfig();
            repoConfig.setLocalRepoRoot(getStringValue(row, "local_repo_root"));
            repoConfig.setUsername(getStringValue(row, "username"));
            repoConfig.setPassword(getStringValue(row, "password"));
            config.setRepositoryConfig(repoConfig);
            result.put(config.getRepo(), config);
        }

        return result;
    }

    /**
     * 根据仓库名查询
     */
    public MultiRepositoryConfig findByRepo(String repo) {
        String sql = "SELECT repo, type, local_repo_root, username, password FROM easy_repo WHERE repo = ?";
        List<Map<String, Object>> rows = dbManager.query(sql, repo);

        if (rows.isEmpty()) {
            return null;
        }

        Map<String, Object> row = rows.get(0);
        MultiRepositoryConfig config = new MultiRepositoryConfig();
        config.setRepo(getStringValue(row, "repo"));
        config.setType(getStringValue(row, "type"));
        RepositoryConfig repoConfig = new RepositoryConfig();
        repoConfig.setLocalRepoRoot(getStringValue(row, "local_repo_root"));
        repoConfig.setUsername(getStringValue(row, "username"));
        repoConfig.setPassword(getStringValue(row, "password"));
        config.setRepositoryConfig(repoConfig);

        return config;
    }

    /**
     * 插入仓库配置
     */
    public void insert(String repo, String type, String localRepoRoot, String username, String password) {
        String sql = "INSERT INTO easy_repo(repo, type, local_repo_root, username, password) VALUES(?, ?, ?, ?, ?)";
        dbManager.updateWithParams(sql, repo, type, localRepoRoot, username, password);
    }

    /**
     * 更新仓库配置
     */
    public void update(String repo, String localRepoRoot, String username, String password) {
        String sql = "UPDATE easy_repo SET local_repo_root=?, username=?, password=? WHERE repo=?";
        dbManager.updateWithParams(sql, localRepoRoot, username, password, repo);
    }

    /**
     * 删除仓库配置
     */
    public void delete(String repo) {
        String sql = "DELETE FROM easy_repo WHERE repo=?";
        dbManager.updateWithParams(sql, repo);
    }

    /**
     * 获取当前环境
     * @param envType 环境类型 ('host' 或 'repo')
     */
    public String getCurrentEnv(String envType) {
        String sql = "SELECT current_env FROM easy_current_env WHERE env_type=?";
        List<Map<String, Object>> rows = dbManager.query(sql, envType);
        if (rows.isEmpty()) {
            return null;
        }
        return getStringValue(rows.get(0), "current_env");
    }

    /**
     * 更新当前环境
     */
    public void updateCurrentEnv(String currentEnv, String envType) {
        String checkSql = "SELECT COUNT(1) FROM easy_current_env WHERE env_type=?";
        List<Map<String, Object>> checkRows = dbManager.query(checkSql, envType);
        int count = checkRows.isEmpty() ? 0 : getIntValue(checkRows.get(0), "COUNT(1)");

        if (count > 0) {
            String updateSql = "UPDATE easy_current_env SET current_env=? WHERE env_type=?";
            dbManager.updateWithParams(updateSql, currentEnv, envType);
        } else {
            String insertSql = "INSERT INTO easy_current_env(current_env, env_type) VALUES(?, ?)";
            dbManager.updateWithParams(insertSql, currentEnv, envType);
        }
    }

    /**
     * 从Map中获取字符串值
     */
    private String getStringValue(Map<String, Object> map, String key) {
        Object value = map.get(key);
        return value != null ? value.toString() : null;
    }

    /**
     * 从Map中获取整数值
     */
    private int getIntValue(Map<String, Object> map, String key) {
        Object value = map.get(key);
        if (value instanceof Number) {
            return ((Number) value).intValue();
        } else if (value != null) {
            return Integer.parseInt(value.toString());
        }
        return 0;
    }
}
