package com.easy.deploy.mcp.security;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * MCP 安全护栏配置
 * 对应 application.yml 中 easy.mcp.security 前缀
 */
@Component
@ConfigurationProperties(prefix = "easy.mcp.security")
public class EasyMcpSecurityProperties {

    /**
     * 写操作远程路径黑名单（命中路径本身及其子路径均禁止写入；"/" 仅禁止根目录本身）
     */
    private List<String> writeBlacklist = new ArrayList<>(
            Arrays.asList("/", "/etc", "/usr", "/bin", "/sbin", "/boot"));

    /**
     * read_remote_file 单次读取字节数硬上限（防止撑爆 AI 上下文）
     */
    private int readMaxBytesCap = 1024 * 1024;

    /**
     * tail_log 单次读取行数硬上限
     */
    private int tailMaxLines = 1000;

    /**
     * SSH 连接超时（毫秒）
     */
    private int sshConnectTimeoutMs = 10000;

    /**
     * SSH 命令执行/读取超时（毫秒）
     */
    private int sshReadTimeoutMs = 30000;

    public List<String> getWriteBlacklist() {
        return writeBlacklist;
    }

    public void setWriteBlacklist(List<String> writeBlacklist) {
        this.writeBlacklist = writeBlacklist;
    }

    public int getReadMaxBytesCap() {
        return readMaxBytesCap;
    }

    public void setReadMaxBytesCap(int readMaxBytesCap) {
        this.readMaxBytesCap = readMaxBytesCap;
    }

    public int getTailMaxLines() {
        return tailMaxLines;
    }

    public void setTailMaxLines(int tailMaxLines) {
        this.tailMaxLines = tailMaxLines;
    }

    public int getSshConnectTimeoutMs() {
        return sshConnectTimeoutMs;
    }

    public void setSshConnectTimeoutMs(int sshConnectTimeoutMs) {
        this.sshConnectTimeoutMs = sshConnectTimeoutMs;
    }

    public int getSshReadTimeoutMs() {
        return sshReadTimeoutMs;
    }

    public void setSshReadTimeoutMs(int sshReadTimeoutMs) {
        this.sshReadTimeoutMs = sshReadTimeoutMs;
    }
}
