package com.easy.deploy.core.security;

import com.easy.deploy.core.i18n.Messages;

import com.easy.deploy.core.reader.manager.db.DBManager;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.Set;

/**
 * 安全的SQL执行器
 * 提供SQL验证和安全执行功能
 */
@Component
public class SecureSqlExecutor {

    private static final Set<String> ALLOWED_SQL_COMMANDS = Set.of(
        "CREATE", "ALTER", "DROP", "INSERT", "UPDATE", "DELETE", "SELECT", "GRANT", "REVOKE"
    );

    @Autowired
    private DBManager dbManager;

    /**
     * 验证SQL语句是否安全
     */
    public boolean validateSqlStatement(String sql) {
        if (sql == null || sql.trim().isEmpty()) {
            return false;
        }

        String upperSql = sql.trim().toUpperCase();

        // 检查是否以允许的SQL命令开头
        return ALLOWED_SQL_COMMANDS.stream()
            .anyMatch(upperSql::startsWith);
    }

    /**
     * 执行经过验证的SQL语句
     */
    public int executeValidatedSql(String sql, Object... params) {
        if (!validateSqlStatement(sql)) {
            throw new IllegalArgumentException(Messages.get("data.sql.notAllowed"));
        }

        // 进一步验证SQL安全性
        if (containsDangerousKeywords(sql)) {
            throw new IllegalArgumentException(Messages.get("data.sql.dangerous"));
        }

        if (params.length > 0) {
            // 对于带参数的SQL，我们需要先格式化参数到SQL中
            // 注意：这里只是简单实现，实际应用中应使用预编译语句
            String formattedSql = String.format(sql.replace("?", "%s"), params);
            return dbManager.updateWithParams(formattedSql);
        } else {
            return dbManager.updateWithParams(sql);
        }
    }

    /**
     * 检查SQL语句是否包含危险关键字
     */
    private boolean containsDangerousKeywords(String sql) {
        String lowerSql = sql.toLowerCase();
        return lowerSql.contains("drop ") || lowerSql.contains("delete ") ||
               lowerSql.contains("truncate ") || lowerSql.contains("exec(") ||
               lowerSql.contains("execute ") || lowerSql.contains("sp_") ||
               lowerSql.contains("xp_") || lowerSql.contains("0x");
    }
}