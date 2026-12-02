package com.easy.deploy.core.deploy.bean;

/**
 * 输出到操作日志的消息 默认打印时间戳
 */
public class EasyLogMessage {
    private String message;
    private boolean logTimestamp;

    public EasyLogMessage(String message, boolean logTimestamp) {
        this.message = message;
        this.logTimestamp = logTimestamp;
    }

    public EasyLogMessage(String message) {
        this.message = message;
        this.logTimestamp = true;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public boolean isLogTimestamp() {
        return logTimestamp;
    }

    public void setLogTimestamp(boolean logTimestamp) {
        this.logTimestamp = logTimestamp;
    }
}
