package com.easy.deploy.update;

import com.easy.deploy.core.i18n.Messages;

import com.easy.deploy.config.DeployProperties;
import com.easy.deploy.core.reader.manager.db.DBManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;

/**
 * 升级管理
 * Spring Bean管理
 */
@Service
public class UpdateManager {

    private static final Logger log = LoggerFactory.getLogger(UpdateManager.class);

    private final DBManager dbManager;

    private final DeployProperties deployProperties;

    public UpdateManager(DBManager dbManager, DeployProperties deployProperties) {
        this.dbManager = dbManager;
        this.deployProperties = deployProperties;
    }

    /**
     * 检查更新
     */
    public boolean checkUpdate() {
        Resource resource = new ClassPathResource(deployProperties.getUpdateFilePath().replace("classpath:", ""));
        return resource.exists();
    }

    /**
     * 升级
     */
    @Transactional
    public boolean update() {
        Resource resource = new ClassPathResource(deployProperties.getUpdateFilePath().replace("classpath:", ""));
        if (!resource.exists()) {
            return false;
        }
        boolean success = true;
        try {
            success = executeUpdateSqlFile(resource);
        } catch (Exception e) {
            log.error(Messages.log("data.update.log.sqlFileFailed"), e);
            throw new RuntimeException(Messages.get("data.update.failed"), e); // 让事务回滚
        }
        if (success) {
            // 重命名升级文件 - 这里可以实现移动或删除逻辑
            // 注意：实际删除文件需要额外的文件操作逻辑
        }
        return success;
    }

    /**
     * 执行 SQL 文件中的所有语句
     */
    private boolean executeUpdateSqlFile(Resource resource) throws IOException {
        // 读取 SQL 文件内容
        StringBuilder sqlContent = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(resource.getInputStream()))) {
            String line;
            while ((line = reader.readLine()) != null) {
                // 跳过注释和空行
                line = line.trim();
                if (line.isEmpty() || line.startsWith("--") || line.startsWith("/*")) {
                    continue;
                }
                sqlContent.append(line).append(" ");
            }
        }

        // 按分号分割 SQL 语句（简单处理，复杂情况需更严谨的解析）
        String[] sqlStatements = sqlContent.toString().split(";");

        // 执行每条语句
        for (String sql : sqlStatements) {
            sql = sql.trim();
            if (!sql.isEmpty()) {
                try {
                    dbManager.updateWithParams(sql);
                } catch (Exception e) {
                    log.error(Messages.log("data.update.log.sqlFailed"), sql, e);
                    throw e;
                }
            }
        }
        return true;
    }
}
