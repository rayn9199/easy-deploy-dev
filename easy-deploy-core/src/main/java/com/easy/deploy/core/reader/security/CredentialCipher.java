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
 * 密文格式：v2:Base64(IV + 密文)
 * v2 前缀用于区分历史遗留的 AES/ECB 密文（无前缀），
 * 旧格式仅保留解密能力用于兼容与迁移，新加密一律使用 GCM。
 */
public class CredentialCipher {

    /** 新格式密文前缀 */
    public static final String V2_PREFIX = "v2:";

    private static final String ALGORITHM = "AES";
    private static final String GCM_TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int GCM_IV_LENGTH = 12;
    private static final int GCM_TAG_LENGTH_BITS = 128;

    private CredentialCipher() {
    }

    /**
     * 是否为新版（GCM）密文
     */
    public static boolean isV2(String text) {
        return text != null && text.startsWith(V2_PREFIX);
    }

    /**
     * AES/GCM 加密，输出 v2:Base64(IV + 密文)
     */
    public static String encrypt(String plainText) {
        try {
            byte[] iv = new byte[GCM_IV_LENGTH];
            new SecureRandom().nextBytes(iv);

            Cipher cipher = Cipher.getInstance(GCM_TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, secretKey(), new GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv));
            byte[] encrypted = cipher.doFinal(plainText.getBytes(StandardCharsets.UTF_8));

            byte[] payload = new byte[iv.length + encrypted.length];
            System.arraycopy(iv, 0, payload, 0, iv.length);
            System.arraycopy(encrypted, 0, payload, iv.length, encrypted.length);
            return V2_PREFIX + Base64.getEncoder().encodeToString(payload);
        } catch (Exception e) {
            throw new RuntimeException(Messages.get("data.cipher.encryptFailed"), e);
        }
    }

    /**
     * 解密 v2 格式密文
     */
    public static String decrypt(String cipherText) {
        if (!isV2(cipherText)) {
            throw new IllegalArgumentException(Messages.get("data.cipher.notV2"));
        }
        try {
            byte[] payload = Base64.getDecoder().decode(cipherText.substring(V2_PREFIX.length()));
            byte[] iv = new byte[GCM_IV_LENGTH];
            byte[] encrypted = new byte[payload.length - GCM_IV_LENGTH];
            System.arraycopy(payload, 0, iv, 0, GCM_IV_LENGTH);
            System.arraycopy(payload, GCM_IV_LENGTH, encrypted, 0, encrypted.length);

            Cipher cipher = Cipher.getInstance(GCM_TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), new GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv));
            return new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new RuntimeException(Messages.get("data.cipher.decryptFailed"), e);
        }
    }

    /**
     * 历史遗留 AES/ECB 解密（仅用于兼容旧密文，禁止用于加密）
     */
    static String decryptLegacyEcb(String cipherText) throws Exception {
        SecretKeySpec key = secretKey();
        Cipher cipher = Cipher.getInstance("AES/ECB/pkcs5padding");
        cipher.init(Cipher.DECRYPT_MODE, key);
        try {
            byte[] decrypted = cipher.doFinal(Base64.getDecoder().decode(cipherText));
            return new String(decrypted, StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new Exception(Messages.get("data.cipher.notEncrypted"));
        }
    }

    private static SecretKeySpec secretKey() {
        return new SecretKeySpec(SecurityConstant.RSA_KEY.getBytes(StandardCharsets.UTF_8), ALGORITHM);
    }
}
