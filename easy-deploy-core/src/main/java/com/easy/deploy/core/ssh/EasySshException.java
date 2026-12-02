package com.easy.deploy.core.ssh;

/**
 * SSH/SFTP 操作异常
 */
public class EasySshException extends RuntimeException {

    public EasySshException(String message) {
        super(message);
    }

    public EasySshException(String message, Throwable cause) {
        super(message, cause);
    }
}
