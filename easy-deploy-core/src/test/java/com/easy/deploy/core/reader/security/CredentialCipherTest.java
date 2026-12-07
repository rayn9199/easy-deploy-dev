package com.easy.deploy.core.reader.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.SecureRandom;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CredentialCipherTest {

    private static final String LEGACY_KEY = "2023051820230518";

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() {
        System.setProperty(MachineKeyProvider.KEY_FILE_PROPERTY,
                tempDir.resolve(".easy-deploy.key").toString());
        MachineKeyProvider.resetForTests();
    }

    @Test
    void encryptProducesV3AndRoundTrips() {
        String cipher = CredentialCipher.encrypt("s3cret");
        assertTrue(CredentialCipher.isV3(cipher));
        assertFalse(CredentialCipher.isV2(cipher));
        assertEquals("s3cret", CredentialCipher.decrypt(cipher));
    }

    @Test
    void encryptUsesRandomIv() {
        assertNotEquals(CredentialCipher.encrypt("same"), CredentialCipher.encrypt("same"));
    }

    @Test
    void decryptsLegacyV2Ciphertext() throws Exception {
        String v2 = "v2:" + gcmWithLegacyKey("old-password");
        assertEquals("old-password", CredentialCipher.decrypt(v2));
        assertEquals("old-password", RSAUtils.decrypt(v2));
    }

    @Test
    void decryptsLegacyEcbCiphertext() throws Exception {
        Cipher cipher = Cipher.getInstance("AES/ECB/pkcs5padding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(LEGACY_KEY.getBytes(StandardCharsets.UTF_8), "AES"));
        String ecb = Base64.getEncoder().encodeToString(cipher.doFinal("ancient".getBytes(StandardCharsets.UTF_8)));
        assertEquals("ancient", RSAUtils.decrypt(ecb));
    }

    @Test
    void rejectsUnknownFormat() {
        assertThrows(IllegalArgumentException.class, () -> CredentialCipher.decrypt("plain-text"));
    }

    @Test
    void differentMachineKeyCannotDecrypt() {
        String cipher = CredentialCipher.encrypt("top-secret");
        System.setProperty(MachineKeyProvider.KEY_FILE_PROPERTY,
                tempDir.resolve("other/.easy-deploy.key").toString());
        MachineKeyProvider.resetForTests();
        assertThrows(RuntimeException.class, () -> CredentialCipher.decrypt(cipher));
    }

    @Test
    void machineKeyFileIsCreatedWithRestrictedPermissions() throws Exception {
        Path keyFile = tempDir.resolve(".easy-deploy.key");
        CredentialCipher.encrypt("trigger");
        assertTrue(Files.isRegularFile(keyFile));
        byte[] key = Base64.getDecoder().decode(Files.readString(keyFile).trim());
        assertEquals(32, key.length);
        if (Files.getFileAttributeView(keyFile, PosixFileAttributeView.class) != null) {
            assertEquals(PosixFilePermissions.fromString("rw-------"),
                    Files.getPosixFilePermissions(keyFile));
        }
        // 同一文件加载出的密钥可以解密
        MachineKeyProvider.resetForTests();
        String cipher = CredentialCipher.encrypt("again");
        assertEquals("again", CredentialCipher.decrypt(cipher));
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
