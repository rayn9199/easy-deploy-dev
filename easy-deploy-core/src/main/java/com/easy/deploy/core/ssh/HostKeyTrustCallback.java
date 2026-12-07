package com.easy.deploy.core.ssh;

/**
 * 未知主机密钥信任回调（TOFU, trust-on-first-use）。
 *
 * 桌面端注册弹窗确认实现；MCP 端保持默认（拒绝），
 * 用户需先在桌面端信任该主机（两端共享同一 known_hosts 文件）。
 */
@FunctionalInterface
public interface HostKeyTrustCallback {

    /**
     * @param host      主机（非标准端口时为 [ip]:port 形式）
     * @param keyAlgorithm 主机密钥算法（如 ssh-ed25519、ecdsa-sha2-nistp256、ssh-rsa）
     * @param sha256Fingerprint 主机密钥 SHA256 指纹（Base64，不带 SHA256: 前缀）
     * @return true 表示信任并写入 known_hosts
     */
    boolean trust(String host, String keyAlgorithm, String sha256Fingerprint);
}
