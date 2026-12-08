package com.easy.deploy.core.ssh;

import java.nio.charset.StandardCharsets;

/**
 * 远程命令执行结果
 * 底层保存原始字节，String 访问器按 UTF-8 解码；
 * 原始字节访问器供 GBK 等异编码场景（如热部署输出）使用。
 */
public class EasySshExecResult {

    private final int exitCode;
    private final byte[] stdoutBytes;
    private final byte[] stderrBytes;

    public EasySshExecResult(int exitCode, String stdout, String stderr) {
        this(exitCode,
                stdout != null ? stdout.getBytes(StandardCharsets.UTF_8) : new byte[0],
                stderr != null ? stderr.getBytes(StandardCharsets.UTF_8) : new byte[0]);
    }

    public EasySshExecResult(int exitCode, byte[] stdout, byte[] stderr) {
        this.exitCode = exitCode;
        this.stdoutBytes = stdout != null ? stdout : new byte[0];
        this.stderrBytes = stderr != null ? stderr : new byte[0];
    }

    public int getExitCode() {
        return exitCode;
    }

    public String getStdout() {
        return new String(stdoutBytes, StandardCharsets.UTF_8);
    }

    public String getStderr() {
        return new String(stderrBytes, StandardCharsets.UTF_8);
    }

    public byte[] getStdoutBytes() {
        return stdoutBytes;
    }

    public byte[] getStderrBytes() {
        return stderrBytes;
    }
}
