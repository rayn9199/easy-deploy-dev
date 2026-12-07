package com.easy.deploy.core.reader.security;

import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.core.util.AppPaths;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.EnumSet;
import java.util.List;

/**
 * 机器级加密密钥：每台机器首次启动时随机生成，存于数据目录的 .easy-deploy.key。
 *
 * 取代早期硬编码在源码中的共享密钥（SecurityConstant.RSA_KEY 仅保留用于解密历史密文）。
 * 密钥文件需按仅当前用户可读写保护：POSIX 设 600 权限，Windows 设仅属主可访问的 ACL。
 * 可用系统属性 easy.deploy.keyFile 指定其他路径。
 */
public final class MachineKeyProvider {

    public static final String KEY_FILE_PROPERTY = "easy.deploy.keyFile";
    private static final String KEY_FILE_NAME = ".easy-deploy.key";
    private static final int KEY_BYTES = 32;

    private static final Logger log = LoggerFactory.getLogger(MachineKeyProvider.class);

    private static volatile SecretKeySpec cached;

    private MachineKeyProvider() {
    }

    public static SecretKeySpec machineKey() {
        if (cached == null) {
            synchronized (MachineKeyProvider.class) {
                if (cached == null) {
                    cached = loadOrCreate();
                }
            }
        }
        return cached;
    }

    static Path keyFilePath() {
        String override = System.getProperty(KEY_FILE_PROPERTY);
        if (override != null && !override.isBlank()) {
            return Path.of(override).toAbsolutePath();
        }
        return AppPaths.resolve(KEY_FILE_NAME).toPath();
    }

    private static SecretKeySpec loadOrCreate() {
        Path path = keyFilePath();
        try {
            if (Files.isRegularFile(path)) {
                byte[] key = Base64.getDecoder().decode(Files.readString(path).trim());
                if (key.length != 16 && key.length != 24 && key.length != 32) {
                    throw new IOException("invalid key length: " + key.length);
                }
                return new SecretKeySpec(key, "AES");
            }
            return createKey(path);
        } catch (Exception e) {
            throw new IllegalStateException(Messages.get("data.cipher.keyLoadFailed", path), e);
        }
    }

    private static SecretKeySpec createKey(Path path) throws IOException {
        byte[] key = new byte[KEY_BYTES];
        new SecureRandom().nextBytes(key);
        if (path.getParent() != null) {
            Files.createDirectories(path.getParent());
        }
        boolean posix = Files.getFileAttributeView(path, PosixFileAttributeView.class) != null
                || path.getFileSystem().supportedFileAttributeViews().contains("posix");
        if (posix) {
            Files.createFile(path, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
        } else {
            Files.createFile(path);
        }
        Files.writeString(path, Base64.getEncoder().encodeToString(key));
        if (!posix) {
            restrictToOwner(path);
        }
        return new SecretKeySpec(key, "AES");
    }

    /**
     * 非 POSIX 系统（Windows）尽力把密钥文件限制为仅属主可访问
     */
    private static void restrictToOwner(Path path) {
        try {
            AclFileAttributeView view = Files.getFileAttributeView(path, AclFileAttributeView.class);
            if (view == null) {
                return;
            }
            AclEntry entry = AclEntry.newBuilder()
                    .setType(AclEntryType.ALLOW)
                    .setPrincipal(view.getOwner())
                    .setPermissions(EnumSet.allOf(AclEntryPermission.class))
                    .build();
            view.setAcl(List.of(entry));
        } catch (Exception e) {
            log.warn("Failed to restrict key file ACL: {}", e.getMessage());
        }
    }

    /**
     * 仅供测试：清除缓存的密钥，下次调用重新从文件加载
     */
    static void resetForTests() {
        cached = null;
    }
}
