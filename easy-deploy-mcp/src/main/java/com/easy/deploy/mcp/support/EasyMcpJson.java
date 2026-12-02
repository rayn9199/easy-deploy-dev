package com.easy.deploy.mcp.support;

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
            return "{\"success\":false,\"error\":\"结果序列化失败: " + e.getMessage() + "\"}";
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
        return text.substring(0, maxLength) + "...(已截断,共" + text.length() + "字符)";
    }
}
