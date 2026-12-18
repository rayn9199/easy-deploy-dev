package com.easy.deploy.mcp.security;

import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.mcp.support.EasyMcpException;
import org.springframework.stereotype.Component;

/**
 * MCP 安全护栏
 * 对写操作目标路径做黑名单校验，对读操作做量级限制
 */
@Component
public class EasyMcpSecurityGuard {

    /**
     * read_remote_file 默认读取上限：64KB
     */
    public static final int DEFAULT_READ_MAX_BYTES = 64 * 1024;

    /**
     * tail_log 默认行数
     */
    public static final int DEFAULT_TAIL_LINES = 100;

    private final EasyMcpSecurityProperties properties;

    public EasyMcpSecurityGuard(EasyMcpSecurityProperties properties) {
        this.properties = properties;
    }

    /**
     * 归一化远程路径：反斜杠转正斜杠、去除尾部斜杠、校验绝对路径与路径穿越
     */
    public String normalizeRemotePath(String path) {
        if (path == null || path.isBlank()) {
            throw new EasyMcpException(Messages.get("mcp.security.pathRequired"));
        }
        String normalized = path.trim().replace('\\', '/');
        if (normalized.contains("..")) {
            throw new EasyMcpException(Messages.get("mcp.security.pathTraversal", path));
        }
        if (!normalized.startsWith("/")) {
            throw new EasyMcpException(Messages.get("mcp.security.pathNotAbsolute", path));
        }
        while (normalized.length() > 1 && normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized;
    }

    /**
     * 校验写操作目标路径不在黑名单中，返回归一化后的路径
     */
    public String checkWritePathAllowed(String path) {
        String normalized = normalizeRemotePath(path);
        for (String entry : properties.getWriteBlacklist()) {
            if (entry == null || entry.isBlank()) {
                continue;
            }
            String black = entry.trim().replace('\\', '/');
            while (black.length() > 1 && black.endsWith("/")) {
                black = black.substring(0, black.length() - 1);
            }
            if ("/".equals(black)) {
                // 根目录只拦截向 / 本身写入，不拦截 /opt、/home 等正常目录
                if ("/".equals(normalized)) {
                    throw new EasyMcpException(Messages.get("mcp.security.rootBlocked"));
                }
                continue;
            }
            if (normalized.equals(black) || normalized.startsWith(black + "/")) {
                throw new EasyMcpException(Messages.get("mcp.security.systemPathBlocked", black, normalized));
            }
        }
        return normalized;
    }

    /**
     * 限制 read_remote_file 的 maxBytes：默认 64KB，上限 readMaxBytesCap
     */
    public int capMaxBytes(Integer maxBytes) {
        if (maxBytes == null) {
            return DEFAULT_READ_MAX_BYTES;
        }
        if (maxBytes < 1) {
            return DEFAULT_READ_MAX_BYTES;
        }
        return Math.min(maxBytes, properties.getReadMaxBytesCap());
    }

    /**
     * 限制 tail_log 的 lines：默认 100，上限 tailMaxLines
     */
    public int capLines(Integer lines) {
        if (lines == null) {
            return DEFAULT_TAIL_LINES;
        }
        if (lines < 1) {
            return DEFAULT_TAIL_LINES;
        }
        return Math.min(lines, properties.getTailMaxLines());
    }
}
