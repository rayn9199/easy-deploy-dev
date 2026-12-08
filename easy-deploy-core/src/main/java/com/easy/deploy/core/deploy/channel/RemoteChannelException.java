package com.easy.deploy.core.deploy.channel;

/**
 * 远程通道操作失败（SFTP/Agent 通道共用的运行时异常）
 */
public class RemoteChannelException extends RuntimeException {

    public RemoteChannelException(String message) {
        super(message);
    }

    public RemoteChannelException(String message, Throwable cause) {
        super(message, cause);
    }
}
