package com.easy.deploy.core.deploy.bean;

/**
 * 输出到操作日志的消息 默认打印时间戳
 */
public class EasyLogMessage {

    /** 日志级别 */
    public static final String LEVEL_INFO = "INFO";
    public static final String LEVEL_WARN = "WARN";
    public static final String LEVEL_ERROR = "ERROR";

    private String message;
    private boolean logTimestamp;
    private String level = LEVEL_INFO;

    public EasyLogMessage(String message, boolean logTimestamp) {
        this.message = message;
        this.logTimestamp = logTimestamp;
    }

    public EasyLogMessage(String message) {
        this.message = message;
        this.logTimestamp = true;
    }

    public EasyLogMessage(String message, boolean logTimestamp, String level) {
        this.message = message;
        this.logTimestamp = logTimestamp;
        this.level = level;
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

    public String getLevel() {
        return level;
    }

    public void setLevel(String level) {
        this.level = level;
    }
}
