package com.easy.deploy.core.support;

import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import org.apache.sshd.common.channel.ChannelFactory;
import org.apache.sshd.common.signature.BuiltinSignatures;
import org.apache.sshd.common.file.virtualfs.VirtualFileSystemFactory;
import org.apache.sshd.server.Environment;
import org.apache.sshd.server.channel.ChannelSession;
import org.apache.sshd.server.channel.ChannelSessionFactory;
import org.apache.sshd.server.ExitCallback;
import org.apache.sshd.server.SshServer;
import org.apache.sshd.server.command.Command;
import org.apache.sshd.server.forward.AcceptAllForwardingFilter;
import org.apache.sshd.server.forward.DirectTcpipFactory;
import org.apache.sshd.server.keyprovider.SimpleGeneratorHostKeyProvider;
import org.apache.sshd.sftp.server.SftpSubsystemFactory;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 进程内嵌入式 SSH 服务器（Apache SSHD），用于部署/备份/回滚的集成测试。
 *
 * 提供密码认证 + SFTP 子系统；exec 通道由内置的最小命令实现支撑（不依赖系统shell，
 * 跨平台可用）：cp -p、md5sum、rm -f/-rf、retransform.sh。SFTP 根是 rootDir 的虚拟
 * 文件系统：测试中的"远程路径"一律用 POSIX 虚拟路径（如 /remote/sub/a.txt），
 * 与生产环境的 Linux 远端一致；用 {@link #sftpPath(Path)} 和 {@link #localPath(String)}
 * 在虚拟路径与本地路径之间转换。
 */
public class EmbeddedSshServer implements AutoCloseable {

    public static final String USERNAME = "tester";
    public static final String PASSWORD = "test-secret";

    private final SshServer sshd;
    private final int port;
    private final Path rootDir;

    public EmbeddedSshServer(Path hostKeyDir) throws IOException {
        this(hostKeyDir, false);
    }

    /**
     * @param enableForwarding 是否允许 direct-tcpip 转发（模拟堡垒机时开启）
     */
    public EmbeddedSshServer(Path hostKeyDir, boolean enableForwarding) throws IOException {
        this(hostKeyDir, enableForwarding, List.of());
    }

    public EmbeddedSshServer(Path hostKeyDir, boolean enableForwarding,
                             List<BuiltinSignatures> rsaSignatures) throws IOException {
        sshd = SshServer.setUpDefaultServer();
        sshd.setHost("127.0.0.1");
        sshd.setPort(0);
        if (enableForwarding) {
            enableDirectTcpipForwarding(sshd);
        }
        Files.createDirectories(hostKeyDir);
        SimpleGeneratorHostKeyProvider keys = new SimpleGeneratorHostKeyProvider(hostKeyDir.resolve("hostkey.pem"));
        if (!rsaSignatures.isEmpty()) {
            keys.setAlgorithm("RSA");
            keys.setKeySize(2048);
            sshd.setSignatureFactories(new ArrayList<>(rsaSignatures));
        }
        sshd.setKeyPairProvider(keys);
        sshd.setPasswordAuthenticator((username, password, session) ->
                PASSWORD.equals(password));
        this.rootDir = Files.createDirectories(hostKeyDir.resolve("fsroot"));
        sshd.setFileSystemFactory(new VirtualFileSystemFactory(rootDir));
        sshd.setSubsystemFactories(List.of(new SftpSubsystemFactory()));
        sshd.setCommandFactory((session, command) -> new MiniCommand(command, rootDir));
        sshd.start();
        this.port = sshd.getPort();
    }

    /**
     * 开启 direct-tcpip 转发：注册 TcpipServerChannel 通道工厂 + 放行转发过滤。
     * SSHD 默认服务器不带该通道，未注册时 direct-tcpip open 会被拒绝。
     */
    private static void enableDirectTcpipForwarding(SshServer server) {
        List<ChannelFactory> factories = new ArrayList<>(server.getChannelFactories());
        if (factories.isEmpty()) {
            factories.add(ChannelSessionFactory.INSTANCE);
        }
        factories.add(DirectTcpipFactory.INSTANCE);
        server.setChannelFactories(factories);
        server.setForwardingFilter(AcceptAllForwardingFilter.INSTANCE);
    }

    public int getPort() {
        return port;
    }

    /**
     * SFTP 虚拟文件系统的本地根目录；测试中的远端/备份目录应建在它下面
     */
    public Path getRoot() {
        return rootDir;
    }

    /**
     * 本地路径（必须位于 {@link #getRoot()} 下）→ SFTP 虚拟 POSIX 路径
     */
    public String sftpPath(Path localUnderRoot) {
        return "/" + rootDir.relativize(localUnderRoot.toAbsolutePath().normalize())
                .toString().replace('\\', '/');
    }

    /**
     * SFTP 虚拟 POSIX 路径 → 本地路径（用于断言文件内容）
     */
    public Path localPath(String sftpPath) {
        String relative = sftpPath.startsWith("/") ? sftpPath.substring(1) : sftpPath;
        return rootDir.resolve(relative);
    }

    /**
     * 构造指向本服务器的主机配置（密码为明文，EasySshClient 解密失败会按明文兜底）
     */
    public HostServerConfig hostConfig(String baseDir, String backupDir) {
        HostServerConfig host = new HostServerConfig();
        host.setIp("127.0.0.1");
        host.setPort(String.valueOf(port));
        host.setUsername(USERNAME);
        host.setPassword(PASSWORD);
        host.setDisplayName("embedded");
        host.setBaseDir(baseDir);
        host.setBackupDir(backupDir);
        return host;
    }

    @Override
    public void close() throws IOException {
        sshd.stop(true);
    }

    /**
     * 最小命令实现：解析单引号包裹的参数，支持 cp -p / md5sum / rm -f / rm -rf / retransform.sh
     */
    static class MiniCommand implements Command {

        private static final Pattern ARG = Pattern.compile("'([^']*)'|(\\S+)");

        private final String command;
        private final Path rootDir;
        private OutputStream out;
        private OutputStream err;
        private ExitCallback callback;

        MiniCommand(String command, Path rootDir) {
            this.command = command;
            this.rootDir = rootDir;
        }

        @Override
        public void setInputStream(InputStream in) {
        }

        @Override
        public void setOutputStream(OutputStream out) {
            this.out = out;
        }

        @Override
        public void setErrorStream(OutputStream err) {
            this.err = err;
        }

        @Override
        public void setExitCallback(ExitCallback callback) {
            this.callback = callback;
        }

        @Override
        public void start(ChannelSession channel, Environment env) {
            Thread thread = new Thread(() -> {
                int code;
                String message = "";
                try {
                    code = execute();
                } catch (Exception e) {
                    code = 1;
                    message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                    write(err, message + "\n");
                }
                callback.onExit(code, message, false);
            }, "embedded-ssh-command");
            thread.setDaemon(true);
            thread.start();
        }

        @Override
        public void destroy(ChannelSession channel) {
        }

        private int execute() throws Exception {
            List<String> args = new ArrayList<>();
            Matcher matcher = ARG.matcher(command);
            while (matcher.find()) {
                args.add(matcher.group(1) != null ? matcher.group(1) : matcher.group(2));
            }
            if (args.isEmpty()) {
                return 1;
            }
            String cmd = args.get(0);
            List<String> positional = new ArrayList<>();
            for (String arg : args.subList(1, args.size())) {
                if (!arg.startsWith("-")) {
                    positional.add(arg);
                }
            }
            switch (cmd) {
                case "cp":
                    Files.copy(resolveLocal(positional.get(0)), resolveLocal(positional.get(1)),
                            StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
                    return 0;
                case "md5sum":
                    write(out, md5(resolveLocal(positional.get(0))) + "  " + positional.get(0) + "\n");
                    return 0;
                case "rm":
                    Path target = resolveLocal(positional.get(0));
                    if (Files.isDirectory(target)) {
                        try (var walk = Files.walk(target)) {
                            walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                                try {
                                    Files.deleteIfExists(path);
                                } catch (IOException ignored) {
                                    // 尽力删除
                                }
                            });
                        }
                    } else {
                        Files.deleteIfExists(target);
                    }
                    return 0;
                case "retransform.sh":
                    return 0;
                default:
                    write(err, "unsupported command: " + cmd + "\n");
                    return 1;
            }
        }

        private Path resolveLocal(String virtualPath) {
            String relative = virtualPath.startsWith("/") ? virtualPath.substring(1) : virtualPath;
            return rootDir.resolve(relative);
        }

        private static void write(OutputStream stream, String text) {
            if (stream == null) {
                return;
            }
            try {
                stream.write(text.getBytes(StandardCharsets.UTF_8));
                stream.flush();
            } catch (IOException ignored) {
                // 输出失败不影响命令结果
            }
        }

        private static String md5(Path path) throws Exception {
            MessageDigest digest = MessageDigest.getInstance("MD5");
            try (InputStream in = Files.newInputStream(path)) {
                byte[] buffer = new byte[8192];
                int len;
                while ((len = in.read(buffer)) != -1) {
                    digest.update(buffer, 0, len);
                }
            }
            StringBuilder sb = new StringBuilder();
            for (byte b : digest.digest()) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        }
    }
}
