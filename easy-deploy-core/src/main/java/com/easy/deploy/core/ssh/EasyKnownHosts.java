package com.easy.deploy.core.ssh;

import com.easy.deploy.core.i18n.Messages;
import com.jcraft.jsch.HostKey;
import com.jcraft.jsch.HostKeyRepository;
import com.jcraft.jsch.JSchException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;

/**
 * 带 TOFU 确认的 known_hosts 仓库。
 *
 * 委托给 JSch 自带的 known_hosts 实现；遇到未知主机时回调 {@link HostKeyTrustCallback}
 * 决定是否信任（信任则写入 known_hosts 文件），回调为空或拒绝时连接失败。
 * 指纹不匹配（密钥变更）由底层实现直接判 CHANGED，连接被拒绝。
 */
public class EasyKnownHosts implements HostKeyRepository {

    private static final Logger log = LoggerFactory.getLogger(EasyKnownHosts.class);

    private final HostKeyRepository delegate;
    private final HostKeyTrustCallback trustCallback;
    private volatile boolean rejected;

    public EasyKnownHosts(HostKeyRepository delegate, HostKeyTrustCallback trustCallback) {
        this.delegate = delegate;
        this.trustCallback = trustCallback;
    }

    @Override
    public int check(String host, byte[] key) {
        int result = delegate.check(host, key);
        if (result != NOT_INCLUDED) {
            return result;
        }
        try {
            HostKey hostKey = new HostKey(host, key);
            String fingerprint = sha256Fingerprint(key);
            if (trustCallback != null && trustCallback.trust(host, hostKey.getType(), fingerprint)) {
                delegate.add(hostKey, null);
                log.info(Messages.log("ssh.log.hostKeyAdded"), host, hostKey.getType(), fingerprint);
                return OK;
            }
        } catch (JSchException e) {
            log.warn(Messages.log("ssh.log.hostKeyCheckError"), e.getMessage());
        }
        rejected = true;
        return CHANGED;
    }

    /**
     * 未知主机密钥是否已被用户（或默认策略）拒绝
     */
    public boolean isRejected() {
        return rejected;
    }

    /**
     * SSH 标准 SHA256 指纹（SHA256:Base64 无前缀部分）
     */
    public static String sha256Fingerprint(byte[] keyBlob) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(keyBlob);
            return Base64.getEncoder().withoutPadding().encodeToString(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public void add(HostKey hostKey, com.jcraft.jsch.UserInfo userInfo) {
        delegate.add(hostKey, userInfo);
    }

    @Override
    public void remove(String host, String type) {
        delegate.remove(host, type);
    }

    @Override
    public void remove(String host, String type, byte[] key) {
        delegate.remove(host, type, key);
    }

    @Override
    public String getKnownHostsRepositoryID() {
        return delegate.getKnownHostsRepositoryID();
    }

    @Override
    public HostKey[] getHostKey() {
        return delegate.getHostKey();
    }

    @Override
    public HostKey[] getHostKey(String host, String type) {
        return delegate.getHostKey(host, type);
    }
}
