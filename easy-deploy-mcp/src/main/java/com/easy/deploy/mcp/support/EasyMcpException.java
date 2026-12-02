package com.easy.deploy.mcp.support;

/**
 * MCP 业务异常
 * 工具执行过程中的可预期错误（参数错误、主机不存在、安全拦截等），
 * 会被转换为 success=false 的 JSON 返回给调用方
 */
public class EasyMcpException extends RuntimeException {

    public EasyMcpException(String message) {
        super(message);
    }

    public EasyMcpException(String message, Throwable cause) {
        super(message, cause);
    }
}
