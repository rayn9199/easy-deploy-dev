package com.easy.deploy.core.reader.security.constant;

public class SecurityConstant {
    /**
     * 早期硬编码的共享密钥。新加密已改用机器级密钥（MachineKeyProvider），
     * 此常量仅保留用于解密 v2/ECB 历史密文，禁止用于加密。
     */
    public static final String RSA_KEY = "2023051820230518";
}
