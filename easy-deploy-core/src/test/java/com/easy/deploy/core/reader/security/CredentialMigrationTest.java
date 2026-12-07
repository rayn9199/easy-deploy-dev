package com.easy.deploy.core.reader.security;

import com.easy.deploy.core.reader.init.EasyDatabaseInit;
import com.easy.deploy.core.reader.manager.db.DBManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sqlite.SQLiteDataSource;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CredentialMigrationTest {

    private static final String LEGACY_KEY = "2023051820230518";

    @TempDir
    Path tempDir;

    private DBManager dbManager;
    private CredentialMigration migration;

    @BeforeEach
    void setUp() {
        System.setProperty(MachineKeyProvider.KEY_FILE_PROPERTY,
                tempDir.resolve(".easy-deploy.key").toString());
        MachineKeyProvider.resetForTests();

        SQLiteDataSource dataSource = new SQLiteDataSource();
        dataSource.setUrl("jdbc:sqlite:" + tempDir.resolve("setting.db"));
        dbManager = new DBManager();
        dbManager.setDataSource(dataSource);
        EasyDatabaseInit databaseInit = new EasyDatabaseInit(dbManager);
        databaseInit.init();
        migration = new CredentialMigration(dbManager, databaseInit);
    }

    @Test
    void migratesV2AndPlaintextToV3() throws Exception {
        String v2 = "v2:" + gcmWithLegacyKey("host-pass");
        dbManager.updateWithParams(
                "INSERT INTO easy_host (env, ip, port, username, password) VALUES (?,?,?,?,?)",
                "dev", "10.0.0.1", "22", "root", v2);
        dbManager.updateWithParams(
                "INSERT INTO easy_host (env, ip, port, username, password) VALUES (?,?,?,?,?)",
                "dev", "10.0.0.2", "22", "root", "plain-pass");

        migration.migrate();

        List<Map<String, Object>> rows = dbManager.query(
                "SELECT password FROM easy_host ORDER BY ip", new Object[]{});
        assertEquals(2, rows.size());
        assertTrue(CredentialCipher.isV3(String.valueOf(rows.get(0).get("password"))));
        assertTrue(CredentialCipher.isV3(String.valueOf(rows.get(1).get("password"))));
        assertEquals("host-pass", CredentialCipher.decrypt(String.valueOf(rows.get(0).get("password"))));
        assertEquals("plain-pass", CredentialCipher.decrypt(String.valueOf(rows.get(1).get("password"))));
    }

    @Test
    void migrateIsIdempotent() {
        migration.migrate();
        dbManager.updateWithParams(
                "INSERT INTO easy_host (env, ip, port, username, password) VALUES (?,?,?,?,?)",
                "dev", "10.0.0.3", "22", "root", CredentialCipher.encrypt("already-v3"));
        migration.migrate();
        List<Map<String, Object>> rows = dbManager.query(
                "SELECT password FROM easy_host WHERE ip = '10.0.0.3'", new Object[]{});
        assertEquals("already-v3", CredentialCipher.decrypt(String.valueOf(rows.get(0).get("password"))));
    }

    private static String gcmWithLegacyKey(String plain) throws Exception {
        byte[] iv = new byte[12];
        new SecureRandom().nextBytes(iv);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE,
                new SecretKeySpec(LEGACY_KEY.getBytes(StandardCharsets.UTF_8), "AES"),
                new GCMParameterSpec(128, iv));
        byte[] encrypted = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
        byte[] payload = new byte[iv.length + encrypted.length];
        System.arraycopy(iv, 0, payload, 0, iv.length);
        System.arraycopy(encrypted, 0, payload, iv.length, encrypted.length);
        return Base64.getEncoder().encodeToString(payload);
    }
}
