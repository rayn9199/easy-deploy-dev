package com.easy.deploy.core.i18n;

import com.easy.deploy.core.reader.manager.db.DBManager;
import org.springframework.context.annotation.DependsOn;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * 读取和保存语言设置（setting.db 的 easy_current_env 表，env_type = 'language'）
 * 修改后需要重启应用才生效。
 */
@Service
@DependsOn("easyDatabaseInit")
public class LanguageManager {

    private final DBManager dbManager;

    public LanguageManager(DBManager dbManager) {
        this.dbManager = dbManager;
    }

    public EasyLanguage getSavedLanguage() {
        List<Map<String, Object>> rows = dbManager.query(
                "select current_env from easy_current_env where env_type = ?", LanguageSettings.ENV_TYPE);
        if (rows.isEmpty()) {
            return EasyLanguage.SYSTEM;
        }
        Object value = rows.get(0).get("current_env");
        return EasyLanguage.fromCode(value == null ? null : value.toString());
    }

    public void saveLanguage(EasyLanguage language) {
        int updated = dbManager.updateWithParams(
                "update easy_current_env set current_env = ? where env_type = ?",
                language.getCode(), LanguageSettings.ENV_TYPE);
        if (updated == 0) {
            dbManager.updateWithParams(
                    "insert into easy_current_env(current_env, env_type) values (?, ?)",
                    language.getCode(), LanguageSettings.ENV_TYPE);
        }
    }
}
