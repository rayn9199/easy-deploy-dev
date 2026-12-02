package com.easy.deploy.core.reader.manager.db;

import com.easy.deploy.core.reader.beans.config.RepoCredentialConfig;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;

/**
 * 仓库凭证数据访问对象
 */
@Repository
public class RepoCredentialDAO {

    @Autowired
    private DBManager dbManager;

    public RepoCredentialDAO() {
    }

    /**
     * 查询所有仓库凭证
     */
    public List<RepoCredentialConfig> findAll() {
        String sql = "SELECT id, repo_type, username, password, description FROM easy_repo_credential ORDER BY id DESC";
        return dbManager.query(sql, new Object[]{}).stream()
                .map(this::mapRowToRepoCredentialConfig)
                .toList();
    }

    /**
     * 根据ID查询仓库凭证
     */
    public RepoCredentialConfig findById(Integer id) {
        String sql = "SELECT id, repo_type, username, password, description FROM easy_repo_credential WHERE id = ?";
        List<Map<String, Object>> rows = dbManager.query(sql, id);
        if (rows.isEmpty()) {
            return null;
        }
        return mapRowToRepoCredentialConfig(rows.get(0));
    }

    /**
     * 根据仓库类型查询凭证
     */
    public List<RepoCredentialConfig> findByRepoType(String repoType) {
        String sql = "SELECT id, repo_type, username, password, description FROM easy_repo_credential WHERE repo_type = ? ORDER BY id DESC";
        return dbManager.query(sql, repoType).stream()
                .map(this::mapRowToRepoCredentialConfig)
                .toList();
    }

    /**
     * 插入仓库凭证
     */
    public void insert(RepoCredentialConfig credential) {
        String sql = "INSERT INTO easy_repo_credential(repo_type, username, password, description) VALUES(?, ?, ?, ?)";
        dbManager.updateWithParams(sql, 
            credential.getRepoType(), 
            credential.getUsername(), 
            credential.getPassword(), 
            credential.getDescription());
    }

    /**
     * 更新仓库凭证
     */
    public void update(RepoCredentialConfig credential) {
        String sql = "UPDATE easy_repo_credential SET repo_type=?, username=?, password=?, description=?, updated_at=CURRENT_TIMESTAMP WHERE id=?";
        dbManager.updateWithParams(sql, 
            credential.getRepoType(), 
            credential.getUsername(), 
            credential.getPassword(), 
            credential.getDescription(), 
            credential.getId());
    }

    /**
     * 删除仓库凭证
     */
    public void deleteById(Integer id) {
        String sql = "DELETE FROM easy_repo_credential WHERE id=?";
        dbManager.updateWithParams(sql, id);
    }

    /**
     * 将Map行数据转换为RepoCredentialConfig对象
     */
    private RepoCredentialConfig mapRowToRepoCredentialConfig(Map<String, Object> row) {
        RepoCredentialConfig config = new RepoCredentialConfig();
        config.setId(getIntegerValue(row, "id"));
        config.setRepoType(getStringValue(row, "repo_type"));
        config.setUsername(getStringValue(row, "username"));
        config.setPassword(getStringValue(row, "password"));
        config.setDescription(getStringValue(row, "description"));
        return config;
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
    private Integer getIntegerValue(Map<String, Object> map, String key) {
        Object value = map.get(key);
        if (value instanceof Number) {
            return ((Number) value).intValue();
        } else if (value != null) {
            return Integer.valueOf(value.toString());
        }
        return null;
    }
}