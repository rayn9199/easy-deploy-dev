package com.easy.deploy.core.reader.security;

import com.easy.deploy.core.i18n.Messages;

import com.easy.deploy.core.reader.init.EasyDatabaseInit;
import com.easy.deploy.core.reader.manager.db.DBManager;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Map;

/**
 * 凭证密文迁移：启动时将历史格式（AES/ECB 或未加密明文）统一升级为 AES/GCM（v2前缀）
 *
 * 所有读取方均通过 RSAUtils.decrypt/CredentialCipher 解密，因此升级存储格式对读取方透明。
 * 迁移幂等：已是v2格式的行跳过。
 */
@Component
public class CredentialMigration {

    private static final Logger log = LoggerFactory.getLogger(CredentialMigration.class);

    /** 表名 -> 主键列名（密码列固定为password） */
    private static final String[][] TABLES = {
        {"easy_host", "id"},
        {"easy_repo", "id"},
        {"easy_repo_credential", "id"}
    };

    private final DBManager dbManager;

    /**
     * 依赖EasyDatabaseInit，确保建表完成后再迁移
     */
    public CredentialMigration(DBManager dbManager, EasyDatabaseInit easyDatabaseInit) {
        this.dbManager = dbManager;
    }

    @PostConstruct
    public void migrate() {
        int total = 0;
        for (String[] table : TABLES) {
            total += migrateTable(table[0]);
        }
        if (total > 0) {
            log.info(Messages.log("data.migration.log.done"), total);
        } else {
            log.debug(Messages.log("data.migration.log.nothing"));
        }
    }

    private static boolean isPrintable(String text) {
        for (char c : text.toCharArray()) {
            if (Character.isISOControl(c) && c != '\t' && c != '\n' && c != '\r') {
                return false;
            }
        }
        return true;
    }

    private int migrateTable(String table) {
        int migrated = 0;
        try {
            List<Map<String, Object>> rows = dbManager.query("SELECT id, password FROM " + table, new Object[]{});
            for (Map<String, Object> row : rows) {
                Object id = row.get("id");
                Object password = row.get("password");
                if (id == null || password == null) {
                    continue;
                }
                String pwd = String.valueOf(password);
                if (!StringUtils.hasText(pwd) || CredentialCipher.isV2(pwd)) {
                    continue;
                }
                // 旧格式先解出明文再按新格式加密；解不出说明历史上就是明文存储，直接加密原文
                String plain;
                try {
                    String decrypted = CredentialCipher.decryptLegacyEcb(pwd);
                    // ECB对任意字节都能"解"出结果，用可打印性校验排除明文被误解的误判
                    plain = isPrintable(decrypted) ? decrypted : pwd;
                } catch (Exception e) {
                    plain = pwd;
                }
                dbManager.updateWithParams(
                    "UPDATE " + table + " SET password = ? WHERE id = ?",
                    CredentialCipher.encrypt(plain), id);
                migrated++;
            }
        } catch (Exception e) {
            // 迁移失败不阻断启动（表可能不存在等场景），读取方仍兼容旧格式
            log.warn(Messages.log("data.migration.log.skipped"), table, e.getMessage());
        }
        return migrated;
    }
}
