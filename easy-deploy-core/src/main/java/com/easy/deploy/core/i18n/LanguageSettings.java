package com.easy.deploy.core.i18n;

import org.sqlite.SQLiteConfig;

import java.io.File;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.Locale;

/**
 * 启动时读取语言设置
 *
 * 在 Spring 启动前直接用只读 JDBC 连接读取 setting.db，这样启动日志、JavaFX 自带的按钮文字（确定/取消）
 * 和 MCP 工具说明都使用选定的语言。数据库不存在或还没有该表时使用 SYSTEM（跟随系统）。
 * 修改语言由 {@link LanguageManager} 写入数据库，重启后生效。
 */
public final class LanguageSettings {

    public static final String ENV_TYPE = "language";
    static final String DEFAULT_DATASOURCE_URL = "jdbc:sqlite:setting.db";

    private LanguageSettings() {
    }

    /**
     * 读取设置并应用到 {@link Messages}；选择了具体语言时同时设置 JVM 默认 Locale
     *
     * @return 生效的语言设置
     */
    public static EasyLanguage applyAtStartup() {
        EasyLanguage language = readSetting(databaseFile());
        apply(language);
        return language;
    }

    static void apply(EasyLanguage language) {
        Locale target = language.toLocale();
        Messages.setLocale(target);
        if (language != EasyLanguage.SYSTEM) {
            // JavaFX 对话框按钮、javac 以外的 JDK 提示文字跟随默认 Locale
            Locale.setDefault(target);
        }
    }

    /**
     * 当前进程使用的数据库文件：spring.datasource.url 系统属性（AppPaths 会设置），否则工作目录下的 setting.db
     */
    static File databaseFile() {
        String url = System.getProperty("spring.datasource.url", DEFAULT_DATASOURCE_URL);
        if (!url.startsWith("jdbc:sqlite:")) {
            return null;
        }
        String path = url.substring("jdbc:sqlite:".length());
        int query = path.indexOf('?');
        if (query >= 0) {
            path = path.substring(0, query);
        }
        return path.isBlank() || ":memory:".equals(path) ? null : new File(path);
    }

    /**
     * 读取保存的语言；文件不存在时不创建
     */
    static EasyLanguage readSetting(File dbFile) {
        if (dbFile == null || !dbFile.isFile()) {
            return EasyLanguage.SYSTEM;
        }
        SQLiteConfig config = new SQLiteConfig();
        config.setReadOnly(true);
        try (Connection connection = config.createConnection("jdbc:sqlite:" + dbFile.getAbsolutePath());
             PreparedStatement statement = connection.prepareStatement(
                     "select current_env from easy_current_env where env_type = ?")) {
            statement.setString(1, ENV_TYPE);
            try (ResultSet rs = statement.executeQuery()) {
                if (rs.next()) {
                    return EasyLanguage.fromCode(rs.getString(1));
                }
            }
        } catch (Exception ignored) {
            // 首次启动还没有 easy_current_env 表
        }
        return EasyLanguage.SYSTEM;
    }
}
