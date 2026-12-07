package com.easy.deploy.core.reader.security;

/**
 * 凭证加解密门面（历史类，保留兼容）
 *
 * @deprecated 此类名为RSA实际早期使用AES/ECB，已被 {@link CredentialCipher}（AES/GCM）取代。
 * encrypt 输出新格式（v3前缀，机器密钥），decrypt 自动识别 v3/v2/历史ECB 三种格式，调用方可无缝继续使用，
 * 新代码请直接使用 CredentialCipher。
 */
@Deprecated
public class RSAUtils {

    /**
     * 加密（AES/GCM，v3格式，机器密钥）
     * @param text 原文
     * @return 密文
     */
    public static String encrypt(String text) {
        return CredentialCipher.encrypt(text);
    }

    /**
     * 解密（自动识别v3/v2新格式与历史ECB格式；无法识别时按原语义抛出"未加密"异常）
     * @param text 密文
     * @return 原文
     */
    public static String decrypt(String text) throws Exception {
        if (CredentialCipher.isV3(text) || CredentialCipher.isV2(text)) {
            return CredentialCipher.decrypt(text);
        }
        return CredentialCipher.decryptLegacyEcb(text);
    }
}
