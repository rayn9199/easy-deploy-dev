package com.easy.deploy.core.ssh;

/**
 * 远程命令执行结果
 */
public class EasySshExecResult {

    private final int exitCode;
    private final String stdout;
    private final String stderr;

    public EasySshExecResult(int exitCode, String stdout, String stderr) {
        this.exitCode = exitCode;
        this.stdout = stdout;
        this.stderr = stderr;
    }

    public int getExitCode() {
        return exitCode;
    }

    public String getStdout() {
        return stdout;
    }

    public String getStderr() {
        return stderr;
    }
}
