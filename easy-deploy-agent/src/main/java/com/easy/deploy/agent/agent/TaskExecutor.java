package com.easy.deploy.agent.agent;

import com.easy.deploy.agent.protocol.Protocol;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Agent 任务执行器：在白名单与允许根目录约束下执行部署相关操作。
 * 安全约束：
 * - 文件操作（写/建目录/读/属性/列目录）的路径必须落在配置的允许根目录之下
 * - 命令执行仅放行白名单（md5sum/cp/rm/mkdir/retransform.sh/tail），且 cp/rm/mkdir/md5sum
 *   的绝对路径参数同样必须落在允许根目录之下
 */
public class TaskExecutor {

    /** 允许执行的命令白名单（第一个 token） */
    private static final Set<String> EXEC_WHITELIST =
            new HashSet<>(Arrays.asList("md5sum", "cp", "rm", "mkdir", "retransform.sh", "tail"));

    /** 需要对其绝对路径参数做根目录校验的命令 */
    private static final Set<String> PATH_CHECKED_COMMANDS =
            new HashSet<>(Arrays.asList("md5sum", "cp", "rm", "mkdir"));

    private static final Pattern ARG = Pattern.compile("'([^']*)'|(\\S+)");

    private final List<Path> allowedRoots;

    public TaskExecutor(List<Path> allowedRoots) {
        this.allowedRoots = new ArrayList<>();
        for (Path root : allowedRoots) {
            this.allowedRoots.add(root.toAbsolutePath().normalize());
        }
    }

    /**
     * 任务执行结果
     */
    public static class Result {
        public int exitCode;
        public String message = "";
        public Map<String, String> fields = new LinkedHashMap<>();
        public byte[] stdout;
    }

    /**
     * 执行任务
     */
    public Result execute(String type, Map<String, String> params, byte[] content) {
        Result result = new Result();
        try {
            switch (type) {
                case Protocol.TYPE_WRITE_FILE:
                    writeFile(params, content, result);
                    return result;
                case Protocol.TYPE_MKDIRS:
                    mkdirs(params.get("path"), result);
                    return result;
                case Protocol.TYPE_READ_FILE:
                    readFile(params.get("path"), result);
                    return result;
                case Protocol.TYPE_STAT:
                    if (params.containsKey("verifyPath")) {
                        boolean exists = verifyPath(requirePath(params.get("path")), "directory".equals(params.get("verifyPath")));
                        result.fields.put("exists", String.valueOf(exists));
                        result.fields.put("pathVerified", "true");
                    } else {
                        stat(params.get("path"), result);
                    }
                    return result;
                case Protocol.TYPE_LIST:
                    list(params.get("path"), result);
                    return result;
                case Protocol.TYPE_EXEC:
                    exec(params, result);
                    return result;
                default:
                    result.exitCode = 1;
                    result.message = "unsupported task type: " + type;
                    return result;
            }
        } catch (Exception e) {
            result.exitCode = 1;
            result.message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            return result;
        }
    }

    private void writeFile(Map<String, String> params, byte[] content, Result result) throws IOException {
        Path path = requirePath(params.get("path"));
        Path parent = path.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.write(path, content != null ? content : new byte[0]);
        long mtime = parseLong(params.get("mtime"), -1);
        if (mtime > 0) {
            path.toFile().setLastModified(mtime);
        }
        result.exitCode = 0;
        result.message = "written " + contentLength(content) + " bytes";
    }

    private void mkdirs(String path, Result result) throws IOException {
        Files.createDirectories(requirePath(path));
        result.exitCode = 0;
    }

    private void readFile(String path, Result result) throws IOException {
        Path target = requirePath(path);
        if (!Files.isRegularFile(target)) {
            result.exitCode = 1;
            result.message = "file not found: " + path;
            return;
        }
        result.stdout = Files.readAllBytes(target);
        result.exitCode = 0;
    }

    private boolean verifyPath(Path target, boolean directory) throws IOException {
        Path current = target.getRoot();
        for (Path component : target) {
            current = current.resolve(component);
            try {
                BasicFileAttributes attrs = Files.readAttributes(current, BasicFileAttributes.class,
                        LinkOption.NOFOLLOW_LINKS);
                boolean expectDirectory = directory || !current.equals(target);
                if (!(expectDirectory ? attrs.isDirectory() : attrs.isRegularFile())) {
                    throw new IOException("Unsafe remote path");
                }
            } catch (NoSuchFileException missing) {
                return false;
            }
        }
        return true;
    }

    private void stat(String path, Result result) throws IOException {
        Path target = requirePath(path);
        result.fields.put("exists", String.valueOf(Files.exists(target)));
        if (Files.exists(target)) {
            result.fields.put("size", String.valueOf(Files.size(target)));
            result.fields.put("mtime", String.valueOf(Files.getLastModifiedTime(target).toMillis() / 1000));
            result.fields.put("dir", String.valueOf(Files.isDirectory(target)));
        }
        result.exitCode = 0;
    }

    private void list(String path, Result result) throws IOException {
        Path target = requirePath(path);
        List<Path> entries = new ArrayList<>();
        try (java.util.stream.Stream<Path> stream = Files.list(target)) {
            stream.forEach(entries::add);
        }
        result.fields.put("count", String.valueOf(entries.size()));
        for (int i = 0; i < entries.size(); i++) {
            Path entry = entries.get(i);
            result.fields.put("name" + i, entry.getFileName().toString());
            result.fields.put("dir" + i, String.valueOf(Files.isDirectory(entry)));
            result.fields.put("size" + i, String.valueOf(Files.size(entry)));
            result.fields.put("mtime" + i, String.valueOf(Files.getLastModifiedTime(entry).toMillis() / 1000));
            String perms = "";
            try {
                perms = PosixFilePermissions.toString(Files.getPosixFilePermissions(entry));
            } catch (Exception ignored) {
                // 非 POSIX 文件系统无权限串
            }
            result.fields.put("perm" + i, perms);
        }
        result.exitCode = 0;
    }

    private void exec(Map<String, String> params, Result result) throws Exception {
        String command = params.get("command");
        if (command == null || command.trim().isEmpty()) {
            result.exitCode = 1;
            result.message = "command is required";
            return;
        }
        List<String> args = tokenize(command);
        if (args.isEmpty()) {
            result.exitCode = 1;
            result.message = "command is required";
            return;
        }
        String name = args.get(0);
        if (!EXEC_WHITELIST.contains(name)) {
            result.exitCode = 1;
            result.message = "command not in whitelist: " + name;
            return;
        }
        if (PATH_CHECKED_COMMANDS.contains(name)) {
            for (String arg : args.subList(1, args.size())) {
                if (arg.startsWith("/")) {
                    requirePath(arg);
                }
            }
        }
        long timeoutMs = parseLong(params.get("timeout"), 60) * 1000L;
        boolean windows = System.getProperty("os.name").toLowerCase().contains("win");
        ProcessBuilder builder = windows
                ? new ProcessBuilder("cmd", "/c", command)
                : new ProcessBuilder("/bin/sh", "-c", command);
        Process process = builder.start();
        ByteArrayOutputStream stdout = new ByteArrayOutputStream();
        ByteArrayOutputStream stderr = new ByteArrayOutputStream();
        Thread outReader = startDrain(process.getInputStream(), stdout);
        Thread errReader = startDrain(process.getErrorStream(), stderr);
        boolean finished = process.waitFor(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS);
        if (!finished) {
            process.destroyForcibly();
            result.exitCode = -1;
            result.message = "command timed out after " + timeoutMs + " ms";
            result.stdout = stdout.toByteArray();
            result.fields.put("stderrB64", Base64.getEncoder().encodeToString(stderr.toByteArray()));
            return;
        }
        outReader.join(2000);
        errReader.join(2000);
        result.exitCode = process.exitValue();
        result.stdout = stdout.toByteArray();
        result.fields.put("stderrB64", Base64.getEncoder().encodeToString(stderr.toByteArray()));
    }

    /**
     * 校验路径必须落在允许根目录之下，返回规范化路径；越界抛异常
     */
    private Path requirePath(String path) {
        if (path == null || path.isEmpty()) {
            throw new IllegalArgumentException("path is required");
        }
        Path normalized = Paths.get(path).toAbsolutePath().normalize();
        if (normalized.toString().contains("..")) {
            throw new IllegalArgumentException("path must not contain '..': " + path);
        }
        for (Path root : allowedRoots) {
            if (normalized.startsWith(root)) {
                return normalized;
            }
        }
        throw new IllegalArgumentException("path is outside the allowed roots: " + path);
    }

    private static List<String> tokenize(String command) {
        List<String> args = new ArrayList<>();
        Matcher matcher = ARG.matcher(command);
        while (matcher.find()) {
            args.add(matcher.group(1) != null ? matcher.group(1) : matcher.group(2));
        }
        return args;
    }

    private static Thread startDrain(InputStream in, ByteArrayOutputStream out) {
        Thread thread = new Thread(() -> {
            try {
                byte[] buffer = new byte[8192];
                int len;
                while ((len = in.read(buffer)) != -1) {
                    out.write(buffer, 0, len);
                }
            } catch (Exception ignored) {
                // 进程销毁时流关闭，忽略
            }
        }, "agent-exec-drain");
        thread.setDaemon(true);
        thread.start();
        return thread;
    }

    private static long parseLong(String value, long fallback) {
        try {
            return value == null ? fallback : Long.parseLong(value);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static int contentLength(byte[] content) {
        return content != null ? content.length : 0;
    }
}
