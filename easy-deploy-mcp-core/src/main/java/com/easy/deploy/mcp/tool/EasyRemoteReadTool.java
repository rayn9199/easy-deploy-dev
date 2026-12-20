package com.easy.deploy.mcp.tool;

import com.easy.deploy.core.deploy.channel.RemoteDirEntry;
import com.easy.deploy.core.deploy.channel.RemoteOperations;
import com.easy.deploy.core.deploy.channel.RemoteSession;
import com.easy.deploy.core.deploy.channel.RemoteSessionFactory;
import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.core.deploy.channel.RemoteFileStat;
import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.easy.deploy.mcp.audit.EasyMcpAuditService;
import com.easy.deploy.mcp.security.EasyMcpSecurityGuard;
import com.easy.deploy.mcp.security.EasyMcpSecurityProperties;
import com.easy.deploy.mcp.service.EasyMcpHostService;
import com.easy.deploy.core.ssh.EasySshClient;
import com.easy.deploy.core.ssh.EasySshExecResult;
import com.easy.deploy.mcp.support.EasyMcpException;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 远程只读工具：列目录、读文件、看日志
 * 所有操作均为只读，不修改远程任何内容。
 * 远程操作经 RemoteSessionFactory 通道抽象（SFTP 或 Agent）。
 */
@Component
public class EasyRemoteReadTool {

    /**
     * 列目录单次最大返回条目数（保护 AI 上下文）
     */
    private static final int LIST_DIR_MAX_ENTRIES = 500;

    private static final DateTimeFormatter TIME_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final EasyMcpHostService hostService;
    private final RemoteSessionFactory channelFactory;
    private final EasyMcpSecurityGuard securityGuard;
    private final EasyMcpSecurityProperties properties;
    private final EasyMcpAuditService auditService;

    public EasyRemoteReadTool(EasyMcpHostService hostService,
                              RemoteSessionFactory channelFactory,
                              EasyMcpSecurityGuard securityGuard,
                              EasyMcpSecurityProperties properties,
                              EasyMcpAuditService auditService) {
        this.hostService = hostService;
        this.channelFactory = channelFactory;
        this.securityGuard = securityGuard;
        this.properties = properties;
        this.auditService = auditService;
    }

    /** Shared desktop transport, including jump hosts and relay configuration. */
    public RemoteSessionFactory sessions() {
        return channelFactory;
    }

    @Tool(name = "list_remote_dir",
            description = "mcp.tool.listRemoteDir.description")
    public Map<String, Object> listRemoteDir(
            @ToolParam(required = true, description = "mcp.tool.param.host") String host,
            @ToolParam(required = true, description = "mcp.tool.listRemoteDir.param.path") String path) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("host", host);
        params.put("path", path);
        return auditService.audited("list_remote_dir", params, () -> listRemoteDir(hostService.resolveHost(host), path, false));
    }

    @Tool(name = "read_remote_file",
            description = "mcp.tool.readRemoteFile.description")
    public Map<String, Object> readRemoteFile(
            @ToolParam(required = true, description = "mcp.tool.param.host") String host,
            @ToolParam(required = true, description = "mcp.tool.readRemoteFile.param.path") String path,
            @ToolParam(required = false, description = "mcp.tool.readRemoteFile.param.maxBytes") Integer maxBytes) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("host", host);
        params.put("path", path);
        params.put("maxBytes", maxBytes);
        return auditService.audited("read_remote_file", params, () -> readRemoteFile(hostService.resolveHost(host), path, maxBytes, false));
    }

    @Tool(name = "tail_log",
            description = "mcp.tool.tailLog.description")
    public Map<String, Object> tailLog(
            @ToolParam(required = true, description = "mcp.tool.param.host") String host,
            @ToolParam(required = true, description = "mcp.tool.tailLog.param.path") String path,
            @ToolParam(required = false, description = "mcp.tool.tailLog.param.lines") Integer lines) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("host", host);
        params.put("path", path);
        params.put("lines", lines);
        return auditService.audited("tail_log", params, () -> tailLog(hostService.resolveHost(host), path, lines, false));
    }

    public Map<String, Object> listRemoteDir(HostServerConfig hostConfig, String path, boolean verifyPath) {
        String remotePath = securityGuard.normalizeRemotePath(path);
        RemoteSession session = channelFactory.open(hostConfig);
        RemoteOperations ops = null;
        try {
            ops = session.newChannel();
            if (verifyPath) {
                ops.verifyPath(remotePath, true);
            }
            List<RemoteDirEntry> entries = ops.list(remotePath);
            List<Map<String, Object>> files = new ArrayList<>();
            boolean truncated = false;
            for (RemoteDirEntry entry : entries) {
                if (files.size() >= LIST_DIR_MAX_ENTRIES) {
                    truncated = true;
                    break;
                }
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("name", entry.getName());
                item.put("isDir", entry.isDir());
                item.put("size", entry.getSize());
                item.put("mtime", TIME_FORMAT.format(
                        Instant.ofEpochSecond(entry.getMtimeSeconds()).atZone(ZoneId.systemDefault())));
                item.put("permissions", entry.getPermissions());
                files.add(item);
            }
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("success", true);
            result.put("host", hostService.describe(hostConfig));
            result.put("path", remotePath);
            result.put("count", files.size());
            result.put("truncated", truncated);
            result.put("files", files);
            return result;
        } catch (EasyMcpException e) {
            throw e;
        } catch (Exception e) {
            throw new EasyMcpException(Messages.get("mcp.remote.listDirFailed", remotePath, e.getMessage()), e);
        } finally {
            if (ops != null) {
                ops.close();
            }
            session.close();
        }
    }

    public Map<String, Object> readRemoteFile(HostServerConfig hostConfig, String path, Integer maxBytes, boolean verifyPath) {
        String remotePath = securityGuard.normalizeRemotePath(path);
        int limit = securityGuard.capMaxBytes(maxBytes);
        RemoteSession session = channelFactory.open(hostConfig);
        RemoteOperations ops = null;
        try {
            ops = session.newChannel();
            if (verifyPath) {
                ops.verifyPath(remotePath, false);
            }
            RemoteFileStat stat = ops.stat(remotePath);
            if (!stat.exists()) {
                throw new EasyMcpException(Messages.get("mcp.remote.fileNotFound", remotePath));
            }
            long remoteSize = stat.getSize();
            byte[] buffer;
            try (InputStream in = ops.read(remotePath)) {
                buffer = in.readNBytes(limit + 1);
            }
            boolean truncated = buffer.length > limit;
            byte[] content = truncated ? Arrays.copyOf(buffer, limit) : buffer;
            boolean likelyBinary = containsNullByte(content);

            Map<String, Object> result = new LinkedHashMap<>();
            result.put("success", true);
            result.put("host", hostService.describe(hostConfig));
            result.put("path", remotePath);
            result.put("remoteSize", remoteSize);
            result.put("returnedBytes", content.length);
            result.put("truncated", truncated);
            result.put("encoding", "UTF-8");
            if (likelyBinary) {
                result.put("warning", Messages.get("mcp.remote.binaryWarning"));
            }
            result.put("content", new String(content, StandardCharsets.UTF_8));
            return result;
        } catch (EasyMcpException e) {
            throw e;
        } catch (Exception e) {
            throw new EasyMcpException(Messages.get("mcp.remote.readFileFailed", remotePath, e.getMessage()), e);
        } finally {
            if (ops != null) {
                ops.close();
            }
            session.close();
        }
    }

    public Map<String, Object> tailLog(HostServerConfig hostConfig, String path, Integer lines, boolean verifyPath) {
        String remotePath = securityGuard.normalizeRemotePath(path);
        int lineCount = securityGuard.capLines(lines);
        RemoteSession session = channelFactory.open(hostConfig);
        try {
            if (verifyPath) {
                try (RemoteOperations ops = session.newChannel()) {
                    ops.verifyPath(remotePath, false);
                }
            }
            String command = "tail -n " + lineCount + " " + EasySshClient.escapeShellArg(remotePath);
            EasySshExecResult execResult =
                    session.exec(command, properties.getSshReadTimeoutMs());
            Map<String, Object> result = new LinkedHashMap<>();
            if (execResult.getExitCode() != 0) {
                result.put("success", false);
                result.put("error", Messages.get("mcp.remote.tailFailed",
                        execResult.getExitCode(), execResult.getStderr()));
            } else {
                result.put("success", true);
                result.put("host", hostService.describe(hostConfig));
                result.put("path", remotePath);
                result.put("lines", lineCount);
                result.put("content", execResult.getStdout());
            }
            return result;
        } finally {
            session.close();
        }
    }

    private boolean containsNullByte(byte[] content) {
        int checkLength = Math.min(content.length, 8192);
        for (int i = 0; i < checkLength; i++) {
            if (content[i] == 0) {
                return true;
            }
        }
        return false;
    }
}
