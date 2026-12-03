package com.easy.deploy.core.i18n;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.MessageFormat;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 国际化文本
 *
 * 资源文件：每个模块在 src/main/resources/i18n/ 下放
 *   bundles.list            本模块的资源名，每行一个，例如 deploy
 *   deploy.properties       英文（默认语言，其他语言缺少的键回退到这里）
 *   deploy_zh.properties    简体中文
 * 文件按 UTF-8 读取。所有模块的 bundles.list 通过 ClassLoader.getResources 自动发现。
 *
 * 两种占位符：
 * - {@link #get(String, Object...)}：界面和返回给用户的文字，java.text.MessageFormat 格式，占位符为 {0}、{1}；
 *   单引号要写成两个（''），否则会被当成转义符吞掉。参数一律按 String.valueOf 转成文字（数字不加千分位）。
 * - {@link #log(String)}：写到日志文件的文字，原样返回 SLF4J 格式的模板，占位符为 {}，单引号不需要转义。
 *   用法：log.info(Messages.log("deploy.log.hostStart"), name, ip)。约定这类键名中包含 ".log."。
 *
 * 键不存在时返回键本身，方便发现遗漏。
 */
public final class Messages {

    public static final String BUNDLE_INDEX = "i18n/bundles.list";

    private static volatile Locale locale = EasyLanguage.SYSTEM.toLocale();
    private static final Map<String, Map<String, String>> CACHE = new ConcurrentHashMap<>();

    private Messages() {
    }

    /**
     * 当前界面语言（只会是 Locale.ENGLISH 或 Locale.SIMPLIFIED_CHINESE）
     */
    public static Locale locale() {
        return locale;
    }

    public static void setLocale(Locale newLocale) {
        locale = newLocale == null ? EasyLanguage.SYSTEM.toLocale() : newLocale;
    }

    /**
     * 当前是否为中文
     */
    public static boolean isChinese() {
        return "zh".equals(locale.getLanguage());
    }

    /**
     * 界面/消息文字（MessageFormat，占位符 {0}）
     */
    public static String get(String key, Object... args) {
        String pattern = table(locale).get(key);
        if (pattern == null) {
            return key;
        }
        Object[] values = new Object[args == null ? 0 : args.length];
        for (int i = 0; i < values.length; i++) {
            Object arg = args[i];
            values[i] = arg instanceof Date ? arg : String.valueOf(arg);
        }
        try {
            return new MessageFormat(pattern, locale).format(values);
        } catch (IllegalArgumentException e) {
            return pattern;
        }
    }

    /**
     * 日志模板（SLF4J，占位符 {}），原样返回
     */
    public static String log(String key) {
        String pattern = table(locale).get(key);
        return pattern == null ? key : pattern;
    }

    public static boolean has(String key) {
        return table(locale).containsKey(key);
    }

    /**
     * 清除缓存（测试用）
     */
    static void clearCache() {
        CACHE.clear();
    }

    /**
     * 指定语言下的全部键值（英文为底，叠加该语言的值）
     */
    static Map<String, String> table(Locale target) {
        String language = target.getLanguage();
        return CACHE.computeIfAbsent(language, Messages::load);
    }

    private static Map<String, String> load(String language) {
        Map<String, String> result = new HashMap<>();
        ClassLoader loader = classLoader();
        for (String bundle : bundleNames(loader)) {
            result.putAll(readProperties(loader, "i18n/" + bundle + ".properties"));
            if (!"en".equals(language)) {
                result.putAll(readProperties(loader, "i18n/" + bundle + "_" + language + ".properties"));
            }
        }
        return Collections.unmodifiableMap(result);
    }

    static ClassLoader classLoader() {
        ClassLoader loader = Messages.class.getClassLoader();
        return loader != null ? loader : ClassLoader.getSystemClassLoader();
    }

    /**
     * 所有模块 bundles.list 中列出的资源名（去重，保持发现顺序）
     */
    static List<String> bundleNames(ClassLoader loader) {
        LinkedHashSet<String> names = new LinkedHashSet<>();
        try {
            Enumeration<URL> urls = loader.getResources(BUNDLE_INDEX);
            while (urls.hasMoreElements()) {
                URL url = urls.nextElement();
                try (InputStream in = url.openStream()) {
                    String content = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                    for (String line : content.split("\\R")) {
                        String name = line.trim();
                        if (!name.isEmpty() && !name.startsWith("#")) {
                            names.add(name);
                        }
                    }
                }
            }
        } catch (IOException ignored) {
            // 没有资源文件时所有键原样返回
        }
        return new ArrayList<>(names);
    }

    static Map<String, String> readProperties(ClassLoader loader, String path) {
        Map<String, String> result = new HashMap<>();
        try (InputStream in = loader.getResourceAsStream(path)) {
            if (in == null) {
                return result;
            }
            Properties properties = new Properties();
            try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                properties.load(reader);
            }
            for (String name : properties.stringPropertyNames()) {
                result.put(name, properties.getProperty(name));
            }
        } catch (IOException ignored) {
            // 读取失败时视为没有该文件
        }
        return result;
    }
}
