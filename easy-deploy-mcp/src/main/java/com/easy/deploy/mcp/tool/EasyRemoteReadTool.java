package com.easy.deploy.mcp.tool;

import com.easy.deploy.core.deploy.util.SftpUtils;
import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.easy.deploy.mcp.audit.EasyMcpAuditService;
import com.easy.deploy.mcp.security.EasyMcpSecurityGuard;
import com.easy.deploy.mcp.security.EasyMcpSecurityProperties;
import com.easy.deploy.mcp.service.EasyMcpHostService;
import com.easy.deploy.core.ssh.EasySshClient;
import com.easy.deploy.core.ssh.EasySshExecResult;
import com.easy.deploy.mcp.support.EasyMcpException;
import com.jcraft.jsch.ChannelSftp;
import com.jcraft.jsch.Session;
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
import java.util.Vector;

/**
 * 远程只读工具：列目录、读文件、看日志
 * 所有操作均为只读，不修改远程任何内容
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
    private final EasySshClient sshClient;
    private final EasyMcpSecurityGuard securityGuard;
    private final EasyMcpSecurityProperties properties;
    private final EasyMcpAuditService auditService;

    public EasyRemoteReadTool(EasyMcpHostService hostService,
                              EasySshClient sshClient,
                              EasyMcpSecurityGuard securityGuard,
                              EasyMcpSecurityProperties properties,
                              EasyMcpAuditService auditService) {
        this.hostService = hostService;
        this.sshClient = sshClient;
        this.securityGuard = securityGuard;
        this.properties = properties;
        this.auditService = auditService;
    }

    @Tool(name = "list_remote_dir",
            description = "列出远程服务器指定目录的内容（名称、类型、大小、修改时间、权限），最多返回500条。只读操作。")
    public Map<String, Object> listRemoteDir(
            @ToolParam(required = true, description = "目标服务器：list_servers 返回的 displayName 或 IP（同名多机时用 ip:port:username）") String host,
            @ToolParam(required = true, description = "远程目录绝对路径，如 /opt/app/logs") String path) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("host", host);
        params.put("path", path);
        return auditService.audited("list_remote_dir", params, () -> doListRemoteDir(host, path));
    }

    @Tool(name = "read_remote_file",
            description = "读取远程服务器文件内容（按UTF-8解码）。默认最多读取64KB，maxBytes上限1MB，超出部分截断并标记truncated。只读操作。")
    public Map<String, Object> readRemoteFile(
            @ToolParam(required = true, description = "目标服务器：list_servers 返回的 displayName 或 IP（同名多机时用 ip:port:username）") String host,
            @ToolParam(required = true, description = "远程文件绝对路径") String path,
            @ToolParam(required = false, description = "最大读取字节数，默认65536，上限1048576") Integer maxBytes) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("host", host);
        params.put("path", path);
        params.put("maxBytes", maxBytes);
        return auditService.audited("read_remote_file", params, () -> doReadRemoteFile(host, path, maxBytes));
    }

    @Tool(name = "tail_log",
            description = "查看远程服务器日志/文本文件末尾内容（SSH执行 tail -n）。默认100行，上限1000行。只读操作。")
    public Map<String, Object> tailLog(
            @ToolParam(required = true, description = "目标服务器：list_servers 返回的 displayName 或 IP（同名多机时用 ip:port:username）") String host,
            @ToolParam(required = true, description = "远程日志文件绝对路径") String path,
            @ToolParam(required = false, description = "读取末尾行数，默认100，上限1000") Integer lines) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("host", host);
        params.put("path", path);
        params.put("lines", lines);
        return auditService.audited("tail_log", params, () -> doTailLog(host, path, lines));
    }

    private Map<String, Object> doListRemoteDir(String host, String path) {
        HostServerConfig hostConfig = hostService.resolveHost(host);
        String remotePath = securityGuard.normalizeRemotePath(path);
        Session session = sshClient.openSession(hostConfig);
        ChannelSftp sftp = null;
        try {
            sftp = sshClient.openSftp(session);
            Vector<?> entries = sftp.ls(remotePath);
            List<Map<String, Object>> files = new ArrayList<>();
            boolean truncated = false;
            for (Object obj : entries) {
                ChannelSftp.LsEntry entry = (ChannelSftp.LsEntry) obj;
                String name = entry.getFilename();
                if (".".equals(name) || "..".equals(name)) {
                    continue;
                }
                if (files.size() >= LIST_DIR_MAX_ENTRIES) {
                    truncated = true;
                    break;
                }
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("name", name);
                item.put("isDir", entry.getAttrs().isDir());
                item.put("size", entry.getAttrs().getSize());
                item.put("mtime", TIME_FORMAT.format(
                        Instant.ofEpochSecond(entry.getAttrs().getMTime()).atZone(ZoneId.systemDefault())));
                item.put("permissions", entry.getAttrs().getPermissionsString());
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
            throw new EasyMcpException("列目录失败 " + remotePath + ": " + e.getMessage(), e);
        } finally {
            sshClient.closeQuietly(sftp);
            sshClient.closeQuietly(session);
        }
    }

    private Map<String, Object> doReadRemoteFile(String host, String path, Integer maxBytes) {
        HostServerConfig hostConfig = hostService.resolveHost(host);
        String remotePath = securityGuard.normalizeRemotePath(path);
        int limit = securityGuard.capMaxBytes(maxBytes);
        Session session = sshClient.openSession(hostConfig);
        ChannelSftp sftp = null;
        try {
            sftp = sshClient.openSftp(session);
            long remoteSize = SftpUtils.getFileSize(sftp, remotePath);
            if (remoteSize < 0) {
                throw new EasyMcpException("远程文件不存在或不可读: " + remotePath);
            }
            byte[] buffer;
            try (InputStream in = sftp.get(remotePath)) {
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
                result.put("warning", "内容包含空字节，疑似二进制文件，解码内容可能无意义");
            }
            result.put("content", new String(content, StandardCharsets.UTF_8));
            return result;
        } catch (EasyMcpException e) {
            throw e;
        } catch (Exception e) {
            throw new EasyMcpException("读取远程文件失败 " + remotePath + ": " + e.getMessage(), e);
        } finally {
            sshClient.closeQuietly(sftp);
            sshClient.closeQuietly(session);
        }
    }

    private Map<String, Object> doTailLog(String host, String path, Integer lines) {
        HostServerConfig hostConfig = hostService.resolveHost(host);
        String remotePath = securityGuard.normalizeRemotePath(path);
        int lineCount = securityGuard.capLines(lines);
        Session session = sshClient.openSession(hostConfig);
        try {
            String command = "tail -n " + lineCount + " " + EasySshClient.escapeShellArg(remotePath);
            EasySshExecResult execResult =
                    sshClient.exec(session, command, properties.getSshReadTimeoutMs());
            Map<String, Object> result = new LinkedHashMap<>();
            if (execResult.getExitCode() != 0) {
                result.put("success", false);
                result.put("error", "tail命令执行失败(exit=" + execResult.getExitCode() + "): "
                        + execResult.getStderr());
            } else {
                result.put("success", true);
                result.put("host", hostService.describe(hostConfig));
                result.put("path", remotePath);
                result.put("lines", lineCount);
                result.put("content", execResult.getStdout());
            }
            return result;
        } finally {
            sshClient.closeQuietly(session);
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
