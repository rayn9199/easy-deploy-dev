package com.easy.deploy.core.reader.security;

/**
 * 凭证加解密门面（历史类，保留兼容）
 *
 * @deprecated 此类名为RSA实际早期使用AES/ECB，已被 {@link CredentialCipher}（AES/GCM）取代。
 * encrypt 输出新格式（v2前缀），decrypt 自动识别新旧两种格式，调用方可无缝继续使用，
 * 新代码请直接使用 CredentialCipher。
 */
@Deprecated
public class RSAUtils {

    /**
     * 加密（AES/GCM，v2格式）
     * @param text 原文
     * @return 密文
     */
    public static String encrypt(String text) {
        return CredentialCipher.encrypt(text);
    }

    /**
     * 解密（自动识别v2新格式与历史ECB格式；无法识别时按原语义抛出"未加密"异常）
     * @param text 密文
     * @return 原文
     */
    public static String decrypt(String text) throws Exception {
        if (CredentialCipher.isV2(text)) {
            return CredentialCipher.decrypt(text);
        }
        return CredentialCipher.decryptLegacyEcb(text);
    }
}
