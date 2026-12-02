package com.easy.deploy.core.deploy.hook;

/**
 * 钩子执行结果
 */
public class EasyHookResult {

    private final boolean success;

    /**
     * 命令退出码，-1表示超时或异常终止
     */
    private final int exitCode;

    /**
     * 命令标准输出
     */
    private final String output;

    /**
     * 失败原因描述（成功时为null）
     */
    private final String errorMessage;

    private EasyHookResult(boolean success, int exitCode, String output, String errorMessage) {
        this.success = success;
        this.exitCode = exitCode;
        this.output = output;
        this.errorMessage = errorMessage;
    }

    public static EasyHookResult success(int exitCode, String output) {
        return new EasyHookResult(true, exitCode, output, null);
    }

    public static EasyHookResult failure(int exitCode, String output, String errorMessage) {
        return new EasyHookResult(false, exitCode, output, errorMessage);
    }

    public boolean isSuccess() {
        return success;
    }

    public int getExitCode() {
        return exitCode;
    }

    public String getOutput() {
        return output;
    }

    public String getErrorMessage() {
        return errorMessage;
    }
}
