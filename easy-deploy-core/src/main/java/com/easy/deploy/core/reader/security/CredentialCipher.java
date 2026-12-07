package com.easy.deploy.core.reader.security;

import com.easy.deploy.core.i18n.Messages;

import com.easy.deploy.core.reader.security.constant.SecurityConstant;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * 凭证加解密（AES/GCM）
 *
 * 密文格式：
 * - v3:Base64(IV + 密文) —— 机器级密钥（{@link MachineKeyProvider}），新加密一律使用；
 * - v2:Base64(IV + 密文) —— 早期硬编码共享密钥，仅保留解密能力用于兼容与迁移；
 * - 无前缀 —— 更早期的 AES/ECB 密文，仅保留解密能力用于兼容与迁移。
 */
public class CredentialCipher {

    /** 机器密钥密文前缀 */
    public static final String V3_PREFIX = "v3:";
    /** 旧共享密钥密文前缀 */
    public static final String V2_PREFIX = "v2:";

    private static final String ALGORITHM = "AES";
    private static final String GCM_TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int GCM_IV_LENGTH = 12;
    private static final int GCM_TAG_LENGTH_BITS = 128;

    private CredentialCipher() {
    }

    /**
     * 是否为 v3（机器密钥）密文
     */
    public static boolean isV3(String text) {
        return text != null && text.startsWith(V3_PREFIX);
    }

    /**
     * 是否为 v2（旧共享密钥）密文
     */
    public static boolean isV2(String text) {
        return text != null && text.startsWith(V2_PREFIX);
    }

    /**
     * AES/GCM 加密（机器密钥），输出 v3:Base64(IV + 密文)
     */
    public static String encrypt(String plainText) {
        try {
            byte[] iv = new byte[GCM_IV_LENGTH];
            new SecureRandom().nextBytes(iv);
            byte[] encrypted = gcm(Cipher.ENCRYPT_MODE, MachineKeyProvider.machineKey(), iv,
                    plainText.getBytes(StandardCharsets.UTF_8));

            byte[] payload = new byte[iv.length + encrypted.length];
            System.arraycopy(iv, 0, payload, 0, iv.length);
            System.arraycopy(encrypted, 0, payload, iv.length, encrypted.length);
            return V3_PREFIX + Base64.getEncoder().encodeToString(payload);
        } catch (Exception e) {
            throw new RuntimeException(Messages.get("data.cipher.encryptFailed"), e);
        }
    }

    /**
     * 解密 v3 / v2 格式密文（按前缀自动选择密钥）
     */
    public static String decrypt(String cipherText) {
        SecretKeySpec key;
        String body;
        if (isV3(cipherText)) {
            key = MachineKeyProvider.machineKey();
            body = cipherText.substring(V3_PREFIX.length());
        } else if (isV2(cipherText)) {
            key = legacyKey();
            body = cipherText.substring(V2_PREFIX.length());
        } else {
            throw new IllegalArgumentException(Messages.get("data.cipher.unsupportedFormat"));
        }
        try {
            byte[] payload = Base64.getDecoder().decode(body);
            byte[] iv = new byte[GCM_IV_LENGTH];
            byte[] encrypted = new byte[payload.length - GCM_IV_LENGTH];
            System.arraycopy(payload, 0, iv, 0, GCM_IV_LENGTH);
            System.arraycopy(payload, GCM_IV_LENGTH, encrypted, 0, encrypted.length);
            return new String(gcm(Cipher.DECRYPT_MODE, key, iv, encrypted), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new RuntimeException(Messages.get("data.cipher.decryptFailed"), e);
        }
    }

    /**
     * 历史遗留 AES/ECB 解密（仅用于兼容旧密文，禁止用于加密）
     */
    static String decryptLegacyEcb(String cipherText) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/ECB/pkcs5padding");
        cipher.init(Cipher.DECRYPT_MODE, legacyKey());
        try {
            byte[] decrypted = cipher.doFinal(Base64.getDecoder().decode(cipherText));
            return new String(decrypted, StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new Exception(Messages.get("data.cipher.notEncrypted"));
        }
    }

    private static byte[] gcm(int mode, SecretKeySpec key, byte[] iv, byte[] data) throws Exception {
        Cipher cipher = Cipher.getInstance(GCM_TRANSFORMATION);
        cipher.init(mode, key, new GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv));
        return cipher.doFinal(data);
    }

    /**
     * 早期硬编码的共享密钥，仅用于解密 v2 / ECB 历史密文
     */
    private static SecretKeySpec legacyKey() {
        return new SecretKeySpec(SecurityConstant.RSA_KEY.getBytes(StandardCharsets.UTF_8), ALGORITHM);
    }
}
