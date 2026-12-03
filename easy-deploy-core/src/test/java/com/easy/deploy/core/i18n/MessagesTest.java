package com.easy.deploy.core.i18n;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

class MessagesTest {

    @TempDir
    Path dir;

    @AfterEach
    void reset() {
        Messages.setLocale(Locale.ENGLISH);
    }

    @Test
    void coreResourcesAreConsistentAndCodeHasNoChineseLiterals() throws Exception {
        List<String> problems = MessageKeyVerifier.verify(Path.of("src/main/java"), List.of("core", "deploy"));
        assertTrue(problems.isEmpty(), String.join("\n", problems));
    }

    @Test
    void switchesLanguageAndFallsBackToKey() {
        Messages.setLocale(Locale.SIMPLIFIED_CHINESE);
        assertEquals("编译成功！", Messages.get("core.compile.success"));
        Messages.setLocale(Locale.ENGLISH);
        assertEquals("Compiled successfully.", Messages.get("core.compile.success"));
        assertEquals("no.such.key", Messages.get("no.such.key"));
    }

    @Test
    void formatsArgumentsAsPlainText() {
        Messages.setLocale(Locale.ENGLISH);
        // 数字按原样输出，不加千分位
        String text = Messages.get("core.compile.mavenTimeout", 12345);
        assertTrue(text.contains("12345"), text);
    }

    @Test
    void logTemplatesKeepSlf4jPlaceholders() {
        Messages.setLocale(Locale.ENGLISH);
        assertTrue(Messages.log("core.compile.log.start").contains("{}"));
    }

    @Test
    void languageCodes() {
        assertEquals(EasyLanguage.EN, EasyLanguage.fromCode("en"));
        assertEquals(EasyLanguage.ZH, EasyLanguage.fromCode("ZH"));
        assertEquals(EasyLanguage.SYSTEM, EasyLanguage.fromCode(null));
        assertEquals(EasyLanguage.SYSTEM, EasyLanguage.fromCode("fr"));
        assertEquals(Locale.SIMPLIFIED_CHINESE, EasyLanguage.ZH.toLocale());
        assertEquals(Locale.ENGLISH, EasyLanguage.EN.toLocale());
    }

    @Test
    void readsSavedLanguageFromDatabase() throws Exception {
        Path db = dir.resolve("setting.db");
        assertEquals(EasyLanguage.SYSTEM, LanguageSettings.readSetting(db.toFile()), "missing file");
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + db);
             Statement s = c.createStatement()) {
            s.execute("create table easy_current_env (id integer primary key, current_env text, env_type text)");
            assertEquals(EasyLanguage.SYSTEM, LanguageSettings.readSetting(db.toFile()), "no row");
            s.execute("insert into easy_current_env(current_env, env_type) values ('en', 'language')");
        }
        assertEquals(EasyLanguage.EN, LanguageSettings.readSetting(db.toFile()));
    }

    @Test
    void databaseFileFromDatasourceUrl() {
        String old = System.getProperty("spring.datasource.url");
        try {
            System.setProperty("spring.datasource.url", "jdbc:sqlite:/tmp/x/setting.db");
            assertEquals(Path.of("/tmp/x/setting.db").toFile(), LanguageSettings.databaseFile());
            System.setProperty("spring.datasource.url", "jdbc:mysql://h/db");
            assertNull(LanguageSettings.databaseFile());
        } finally {
            if (old == null) {
                System.clearProperty("spring.datasource.url");
            } else {
                System.setProperty("spring.datasource.url", old);
            }
        }
    }
}
