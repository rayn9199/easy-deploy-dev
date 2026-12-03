package com.easy.deploy.mcp.support;

import com.easy.deploy.core.i18n.Messages;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * MCP 工具 JSON 输出工具类
 * 统一工具返回格式：{"success": true/false, ...}
 */
public final class EasyMcpJson {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private EasyMcpJson() {
    }

    public static ObjectMapper mapper() {
        return MAPPER;
    }

    /**
     * 对象序列化为 JSON 字符串
     */
    public static String toJson(Object obj) {
        try {
            return MAPPER.writeValueAsString(obj);
        } catch (Exception e) {
            // 序列化失败时手工拼接 JSON，错误信息需要转义
            Map<String, Object> error = errorResult(Messages.get("mcp.json.serializeFailed", e.getMessage()));
            return "{\"success\":false,\"error\":\"" + escapeJson(String.valueOf(error.get("error"))) + "\"}";
        }
    }

    /**
     * 构造错误结果
     */
    public static Map<String, Object> errorResult(String message) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", false);
        result.put("error", message);
        return result;
    }

    private static String escapeJson(String text) {
        StringBuilder sb = new StringBuilder(text.length());
        for (char c : text.toCharArray()) {
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.toString();
    }

    /**
     * 截断字符串（审计摘要用）
     */
    public static String truncate(String text, int maxLength) {
        if (text == null) {
            return null;
        }
        if (text.length() <= maxLength) {
            return text;
        }
        return text.substring(0, maxLength) + Messages.get("mcp.json.truncated", text.length());
    }
}
