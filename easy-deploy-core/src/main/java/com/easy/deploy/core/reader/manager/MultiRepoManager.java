package com.easy.deploy.core.reader.manager;

import com.easy.deploy.core.reader.beans.config.MultiRepositoryConfig;
import com.easy.deploy.core.reader.beans.config.RepositoryConfig;
import com.easy.deploy.core.reader.constant.EasyRepoConstant;
import com.easy.deploy.core.reader.manager.db.DBManager;
import com.easy.deploy.core.reader.manager.db.RepoDAO;
import com.easy.deploy.core.reader.registry.ConfigRegistry;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.DependsOn;
import org.springframework.jdbc.support.rowset.SqlRowSet;
import org.springframework.stereotype.Service;

import java.sql.SQLException;
import java.util.Map;

/**
 * 多仓库管理
 * Spring Bean 管理
 */
@Service
@DependsOn({"easyDatabaseInit", "configRegistry", "repoDAO"})
public class MultiRepoManager {

    private static final Logger log = LoggerFactory.getLogger(MultiRepoManager.class);

    private final DBManager dbManager;

    @Autowired
    private RepoDAO repoDAO;

    @Autowired
    private ConfigRegistry configRegistry;

    private MultiRepositoryConfig currentRepo;

    private Map<String, MultiRepositoryConfig> repoConfigMap;

    public MultiRepoManager(DBManager dbManager) {
        this.dbManager = dbManager;
    }

    @PostConstruct
    public void init() {
        this.repoConfigMap = configRegistry.getRepoConfigMap();
        try {
            String currentEnv = repoDAO.getCurrentEnv("repo");
            if (currentEnv != null && !currentEnv.isEmpty()) {
                setCurrentRepo(this.repoConfigMap.get(currentEnv));
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    /**
     * 保存（新增或更新）仓库配置，但不切换当前工作区。
     * 只有显式的切换动作（switchTo）才会改变当前仓库。
     */
    public void saveOrUpdate(MultiRepositoryConfig repoConfig) throws SQLException {
        String repoName = repoConfig.getRepo();
        RepositoryConfig repositoryConfig = repoConfig.getRepositoryConfig();
        if (EasyRepoConstant.REPO_TYPE_GIT.equals(repoConfig.getType())) {
            repositoryConfig.setUsername("");
            repositoryConfig.setPassword("");
        }
        boolean exists = this.repoConfigMap != null && this.repoConfigMap.containsKey(repoName);
        if (exists) {
            repoDAO.update(repoName, repositoryConfig.getLocalRepoRoot(),
                    repositoryConfig.getUsername(), repositoryConfig.getPassword());
        } else {
            repoDAO.insert(repoName, repoConfig.getType(), repositoryConfig.getLocalRepoRoot(),
                    repositoryConfig.getUsername(), repositoryConfig.getPassword());
        }
        if (this.repoConfigMap != null) {
            this.repoConfigMap.put(repoName, repoConfig);
        }
    }

    /**
     * 切换分支 分支不存在则新增分支
     */
    public void switchTo(MultiRepositoryConfig repoConfig) throws SQLException {
        String branchName = repoConfig.getRepo();
        MultiRepositoryConfig multiRepositoryConfig = this.repoConfigMap.get(branchName);
        RepositoryConfig repositoryConfig = repoConfig.getRepositoryConfig();
        if (EasyRepoConstant.REPO_TYPE_GIT.equals(repoConfig.getType())) {
            repositoryConfig.setUsername("");
            repositoryConfig.setPassword("");
        }
        if (multiRepositoryConfig == null) { // 新增分支
            repoDAO.insert(repoConfig.getRepo(), repoConfig.getType(),
                          repositoryConfig.getLocalRepoRoot(), repositoryConfig.getUsername(),
                          repositoryConfig.getPassword());
            this.repoConfigMap.put(branchName, repoConfig);
            switchTo(repoConfig);
        } else {
            setCurrentRepo(multiRepositoryConfig);
            repoDAO.update(repoConfig.getRepo(), repositoryConfig.getLocalRepoRoot(),
                          repositoryConfig.getUsername(), repositoryConfig.getPassword());
            try {
                // 更新当前仓库配置
                repoDAO.updateCurrentEnv(branchName, "repo");
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
        // 注意：移除了 easyIdeaProjectConfigManager.refresh() 调用以打破循环依赖
        // 如果需要刷新 IDEA 配置，请在调用 switchTo() 后手动调用
    }

    /**
     * 删除仓库后调用：若删除的是当前仓库，则清空当前仓库并持久化清理结果。
     *
     * @return true 表示被删除的正是当前仓库，主窗口需要相应刷新
     */
    public boolean clearCurrentIfCurrent(String repoName) {
        if (this.currentRepo != null && this.currentRepo.getRepo().equals(repoName)) {
            setCurrentRepo(null);
            try {
                repoDAO.updateCurrentEnv("", "repo");
            } catch (Exception e) {
                e.printStackTrace();
            }
            return true;
        }
        return false;
    }

    public void setCurrentRepo(MultiRepositoryConfig currentRepo) {
        this.currentRepo = currentRepo;
    }

    public MultiRepositoryConfig getCurrentRepo() {
        return this.currentRepo;
    }

    public Map<String, MultiRepositoryConfig> getRepoConfigMap() {
        return repoConfigMap;
    }
}
