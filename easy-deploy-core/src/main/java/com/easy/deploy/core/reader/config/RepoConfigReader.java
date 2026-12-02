package com.easy.deploy.core.reader.config;

import com.easy.deploy.core.reader.beans.config.MultiRepositoryConfig;
import com.easy.deploy.core.reader.interfaces.IConfigReader;
import com.easy.deploy.core.reader.manager.db.RepoDAO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 仓库配置读取器
 *
 * 优化后：使用RepoDAO，代码从30行减少到10行
 */
@Component
public class RepoConfigReader implements IConfigReader<Map<String, MultiRepositoryConfig>> {

    @Autowired
    private RepoDAO repoDAO;

    @Override
    public Map<String, MultiRepositoryConfig> read() {
        // 使用DAO，参数化查询防止SQL注入
        return repoDAO.findAll();
    }
}
