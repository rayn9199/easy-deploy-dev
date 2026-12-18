package com.easy.deploy.core.deploy.channel.agent;

import com.easy.deploy.core.deploy.channel.RemoteChannelException;
import com.easy.deploy.core.deploy.channel.RemoteDirEntry;
import com.easy.deploy.core.deploy.channel.RemoteFileStat;
import com.easy.deploy.core.deploy.channel.RemoteOperations;
import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.core.ssh.EasySshExecResult;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Agent 远程操作通道：将 stat/mkdirs/upload/read/list/exec 操作翻译为 relay 任务并同步等待结果。
 * 实例无状态（HTTP 句柄），多线程可共享。
 */
public class AgentRemoteOperations implements RemoteOperations {

    private final RelayClient relayClient;
    private final String relayUrl;
    private final String agentId;
    private final String token;
    private final long resultTimeoutMs;

    public AgentRemoteOperations(RelayClient relayClient, String relayUrl, String agentId,
                                 String token, long resultTimeoutMs) {
        this.relayClient = relayClient;
        this.relayUrl = relayUrl;
        this.agentId = agentId;
        this.token = token;
        this.resultTimeoutMs = resultTimeoutMs;
    }

    @Override
    public RemoteFileStat stat(String path) {
        RelayClient.TaskResult result = runTask("STAT", params("path", path), null);
        if (!"true".equals(result.fields.get("exists"))) {
            return RemoteFileStat.missing();
        }
        return RemoteFileStat.of(longField(result, "size"), longField(result, "mtime"),
                "true".equals(result.fields.get("dir")));
    }

    @Override
    public boolean verifyPath(String path, boolean directory) {
        Map<String, String> request = params("path", path);
        request.put("verifyPath", directory ? "directory" : "file");
        RelayClient.TaskResult result = runTask("STAT", request, null);
        // Old agents ignore unknown parameters. Require explicit verification.
        if (!"true".equals(result.fields.get("pathVerified")) || !result.fields.containsKey("exists")) {
            throw new RemoteChannelException("Agent does not support path verification");
        }
        return "true".equals(result.fields.get("exists"));
    }

    @Override
    public void mkdirs(String dirPath) {
        runTask("MKDIRS", params("path", dirPath), null);
    }

    @Override
    public void ensureParentDir(String filePath) {
        String parent = parentDir(filePath);
        if (parent != null && !parent.isEmpty()) {
            mkdirs(parent);
        }
    }

    @Override
    public void upload(Path localFile, String remotePath) {
        try {
            byte[] content = Files.readAllBytes(localFile);
            Map<String, String> params = params("path", remotePath);
            params.put("mtime", String.valueOf(Files.getLastModifiedTime(localFile).toMillis()));
            runTask("WRITE_FILE", params, content);
        } catch (RemoteChannelException e) {
            throw e;
        } catch (Exception e) {
            throw new RemoteChannelException(Messages.get("channel.uploadFailed", remotePath, e.getMessage()), e);
        }
    }

    @Override
    public InputStream read(String remotePath) {
        RelayClient.TaskResult result = runTask("READ_FILE", params("path", remotePath), null);
        return new ByteArrayInputStream(result.content != null ? result.content : new byte[0]);
    }

    @Override
    public List<RemoteDirEntry> list(String path) {
        RelayClient.TaskResult result = runTask("LIST", params("path", path), null);
        int count = intField(result, "count");
        List<RemoteDirEntry> entries = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            entries.add(new RemoteDirEntry(result.fields.get("name" + i),
                    "true".equals(result.fields.get("dir" + i)),
                    longField(result, "size" + i), longField(result, "mtime" + i),
                    result.fields.getOrDefault("perm" + i, "")));
        }
        return entries;
    }

    @Override
    public EasySshExecResult exec(String command, long timeoutMs) {
        Map<String, String> params = params("command", command);
        params.put("timeout", String.valueOf(Math.max(1, timeoutMs / 1000)));
        RelayClient.TaskResult result = runTask("EXEC", params, null);
        byte[] stderr = new byte[0];
        String stderrB64 = result.fields.get("stderrB64");
        if (stderrB64 != null && !stderrB64.isEmpty()) {
            try {
                stderr = Base64.getDecoder().decode(stderrB64);
            } catch (IllegalArgumentException e) {
                stderr = new byte[0];
            }
        }
        return new EasySshExecResult(result.exitCode,
                result.content != null ? result.content : new byte[0], stderr);
    }

    @Override
    public void close() {
        // 无状态通道，无需关闭
    }

    /**
     * 投递任务并同步等待结果；执行失败（非零退出码之外的任务级失败）抛异常
     */
    private RelayClient.TaskResult runTask(String type, Map<String, String> params, byte[] content) {
        String taskId = relayClient.submitTask(relayUrl, token, agentId, type, params, content);
        RelayClient.TaskResult result = relayClient.awaitResult(relayUrl, token, taskId, resultTimeoutMs);
        // EXEC 的退出码由调用方判断（如md5sum失败需回退）；其余类型按零退出码校验
        if (!"EXEC".equals(type) && result.exitCode != 0) {
            throw new RemoteChannelException(Messages.get("channel.agentTaskFailed", type, result.message));
        }
        return result;
    }

    private static Map<String, String> params(String key, String value) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put(key, value);
        return params;
    }

    /**
     * 获取父目录路径（POSIX 语义，agent 目标为 Linux 服务器）
     */
    private static String parentDir(String path) {
        if (path == null) {
            return null;
        }
        int lastSlash = path.lastIndexOf('/');
        return lastSlash > 0 ? path.substring(0, lastSlash) : null;
    }

    private static long longField(RelayClient.TaskResult result, String name) {
        try {
            return Long.parseLong(result.fields.getOrDefault(name, "-1"));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static int intField(RelayClient.TaskResult result, String name) {
        return (int) longField(result, name);
    }
}
