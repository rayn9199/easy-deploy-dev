package com.easy.deploy.agent.protocol;

import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Relay 与 Agent/Desktop 共享的协议常量与表单编解码（application/x-www-form-urlencoded）。
 * 采用纯文本表单而非 JSON，保持模块零第三方依赖。
 */
public final class Protocol {

    public static final String HEADER_TOKEN = "X-Easy-Token";

    /** 任务类型：写入文件（参数 path,mtime；内容经 /content 通道传输） */
    public static final String TYPE_WRITE_FILE = "WRITE_FILE";
    /** 任务类型：递归建目录（参数 path） */
    public static final String TYPE_MKDIRS = "MKDIRS";
    /** 任务类型：读取文件内容（参数 path；结果经 resultContent 返回） */
    public static final String TYPE_READ_FILE = "READ_FILE";
    /** 任务类型：文件属性（参数 path；结果字段 exists/size/mtime/dir） */
    public static final String TYPE_STAT = "STAT";
    /** 任务类型：列目录（参数 path；结果字段 count,nameN,dirN,sizeN,mtimeN,permN） */
    public static final String TYPE_LIST = "LIST";
    /** 任务类型：白名单命令（参数 command,timeout；结果 stdout=resultContent, stderrB64 字段） */
    public static final String TYPE_EXEC = "EXEC";

    /** 任务状态：内容尚未上传完成（草稿），不可认领 */
    public static final String STATUS_DRAFT = "DRAFT";
    /** 任务状态：等待 agent 认领 */
    public static final String STATUS_PENDING = "PENDING";
    /** 任务状态：已被认领执行中 */
    public static final String STATUS_CLAIMED = "CLAIMED";
    /** 任务状态：执行成功 */
    public static final String STATUS_SUCCESS = "SUCCESS";
    /** 任务状态：执行失败 */
    public static final String STATUS_FAILED = "FAILED";

    private Protocol() {
    }

    /**
     * 表单编码：key=value&...（值经 URL 编码，任意二进制安全）
     */
    public static String encode(Map<String, String> fields) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> entry : fields.entrySet()) {
            if (sb.length() > 0) {
                sb.append('&');
            }
            sb.append(urlEncode(entry.getKey())).append('=').append(urlEncode(entry.getValue()));
        }
        return sb.toString();
    }

    /**
     * 表单解码
     */
    public static Map<String, String> decode(byte[] body) {
        return decode(new String(body, StandardCharsets.UTF_8));
    }

    /**
     * 表单解码
     */
    public static Map<String, String> decode(String body) {
        Map<String, String> fields = new LinkedHashMap<>();
        if (body == null || body.isEmpty()) {
            return fields;
        }
        for (String pair : body.split("&")) {
            int eq = pair.indexOf('=');
            if (eq <= 0) {
                continue;
            }
            fields.put(urlDecode(pair.substring(0, eq)), urlDecode(pair.substring(eq + 1)));
        }
        return fields;
    }

    private static String urlEncode(String value) {
        try {
            return URLEncoder.encode(value == null ? "" : value, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String urlDecode(String value) {
        try {
            return URLDecoder.decode(value, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }
}
