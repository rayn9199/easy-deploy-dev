package com.easy.deploy.core.reader.util;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

/**
 * 编码处理工具类
 *
 * 用于处理Git/SVN差异输出的编码问题，解决中文乱码
 * 通过分析字节流内容来智能检测编码
 */
public final class EncodingUtils {

    private EncodingUtils() {}

    private static final Charset GBK = Charset.forName("GBK");
    private static final Charset UTF8 = StandardCharsets.UTF_8;

    /**
     * 将字节数组转换为字符串，智能检测编码
     * 直接分析字节流内容来判断是UTF-8还是GBK编码
     *
     * @param bytes 字节数组
     * @return 转换后的字符串
     */
    public static String toString(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return "";
        }

        // 检测字节流的实际编码
        if (isValidUtf8WithChinese(bytes)) {
            return new String(bytes, UTF8);
        }
        return new String(bytes, GBK);
    }

    /**
     * 兼容旧接口
     */
    public static String toString(byte[] bytes, java.io.File sourceFile) {
        return toString(bytes);
    }

    /**
     * 检查字节数组是否是有效的UTF-8编码，且包含非ASCII字符
     * 这是最可靠的检测方法：如果能完整解析为UTF-8且包含中文，就是UTF-8
     */
    private static boolean isValidUtf8WithChinese(byte[] bytes) {
        // 检查UTF-8 BOM
        int start = 0;
        if (bytes.length >= 3 &&
            (bytes[0] & 0xFF) == 0xEF &&
            (bytes[1] & 0xFF) == 0xBB &&
            (bytes[2] & 0xFF) == 0xBF) {
            return true; // 有BOM就是UTF-8
        }

        boolean hasMultiByte = false;
        int i = start;

        while (i < bytes.length) {
            int b = bytes[i] & 0xFF;

            if (b < 0x80) {
                // ASCII字符
                i++;
            } else if ((b & 0xE0) == 0xC0) {
                // 2字节序列 (110xxxxx 10xxxxxx)
                if (i + 1 >= bytes.length) return false;
                if ((bytes[i + 1] & 0xC0) != 0x80) return false;
                hasMultiByte = true;
                i += 2;
            } else if ((b & 0xF0) == 0xE0) {
                // 3字节序列 (1110xxxx 10xxxxxx 10xxxxxx) - 中文
                if (i + 2 >= bytes.length) return false;
                if ((bytes[i + 1] & 0xC0) != 0x80) return false;
                if ((bytes[i + 2] & 0xC0) != 0x80) return false;
                hasMultiByte = true;
                i += 3;
            } else if ((b & 0xF8) == 0xF0) {
                // 4字节序列 (11110xxx 10xxxxxx 10xxxxxx 10xxxxxx)
                if (i + 3 >= bytes.length) return false;
                if ((bytes[i + 1] & 0xC0) != 0x80) return false;
                if ((bytes[i + 2] & 0xC0) != 0x80) return false;
                if ((bytes[i + 3] & 0xC0) != 0x80) return false;
                hasMultiByte = true;
                i += 4;
            } else {
                // 不是有效的UTF-8起始字节，说明不是UTF-8编码
                return false;
            }
        }

        // 只有当存在多字节字符时才认为是UTF-8
        // 纯ASCII时默认使用GBK（两者兼容）
        return hasMultiByte;
    }

    /**
     * 获取系统默认编码
     */
    public static Charset getSystemCharset() {
        return GBK;
    }

    /**
     * 检测文件编码（保留兼容性）
     */
    public static Charset detectFileEncoding(java.io.File file) {
        return GBK;
    }
}
