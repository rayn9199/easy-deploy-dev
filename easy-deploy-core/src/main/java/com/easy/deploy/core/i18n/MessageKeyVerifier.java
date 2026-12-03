package com.easy.deploy.core.i18n;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.MessageFormat;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * 国际化资源检查（供各模块的单元测试调用）
 *
 * 检查内容：
 * 1. 代码中 Messages.get("键") / Messages.log("键") 用到的键，在英文和中文资源中都存在；
 * 2. 每个资源的英文文件和中文文件键完全一致；
 * 3. get 类文字能被 MessageFormat 解析，中英文使用的 {n} 占位符一致，且不含 SLF4J 的 {}；
 * 4. log 类文字（键名包含 ".log."）中英文 {} 的个数一致，且不含 {0}；
 * 5. 英文资源中没有中文字符；
 * 6. 源码字符串字面量中没有遗留的中文（注释行，以及行尾带 "i18n-ignore" 注释的行除外）。
 */
public final class MessageKeyVerifier {

    private static final Pattern KEY_USAGE = Pattern.compile("Messages\\s*\\.\\s*(get|log)\\(\\s*\"([^\"]+)\"");
    private static final Pattern CJK = Pattern.compile("[\\u4e00-\\u9fff\\u3000-\\u303f\\uff00-\\uffef]");
    private static final Pattern STRING_LITERAL = Pattern.compile("\"(?:[^\"\\\\\\n]|\\\\.)*\"");
    private static final Pattern MESSAGE_FORMAT_ARG = Pattern.compile("\\{(\\d+)[^}]*}");
    private static final String IGNORE_MARKER = "i18n-ignore";

    private MessageKeyVerifier() {
    }

    /**
     * 执行所有检查
     *
     * @param sourceRoot 模块的 src/main/java
     * @param bundles    本模块负责检查的资源名（其他模块的键通过 classpath 也能查到）
     * @return 问题列表，为空表示全部通过
     */
    public static List<String> verify(Path sourceRoot, Collection<String> bundles) throws IOException {
        List<String> problems = new ArrayList<>();
        ClassLoader loader = Messages.classLoader();
        Map<String, String> allEn = new HashMap<>();
        Map<String, String> allZh = new HashMap<>();
        for (String bundle : Messages.bundleNames(loader)) {
            allEn.putAll(Messages.readProperties(loader, "i18n/" + bundle + ".properties"));
            allZh.putAll(Messages.readProperties(loader, "i18n/" + bundle + "_zh.properties"));
        }

        // 2-5：本模块资源
        for (String bundle : bundles) {
            Map<String, String> en = Messages.readProperties(loader, "i18n/" + bundle + ".properties");
            Map<String, String> zh = Messages.readProperties(loader, "i18n/" + bundle + "_zh.properties");
            if (en.isEmpty()) {
                problems.add("bundle " + bundle + ".properties is missing or empty");
            }
            for (String key : new TreeSet<>(en.keySet())) {
                if (!zh.containsKey(key)) {
                    problems.add(bundle + "_zh.properties is missing key " + key);
                }
            }
            for (String key : new TreeSet<>(zh.keySet())) {
                if (!en.containsKey(key)) {
                    problems.add(bundle + ".properties is missing key " + key);
                }
            }
            for (String key : new TreeSet<>(en.keySet())) {
                String enValue = en.get(key);
                String zhValue = zh.get(key);
                if (CJK.matcher(enValue).find()) {
                    problems.add(bundle + ".properties: " + key + " contains Chinese: " + enValue);
                }
                if (zhValue == null) {
                    continue;
                }
                if (isLogKey(key)) {
                    if (count(enValue, "{}") != count(zhValue, "{}")) {
                        problems.add(key + ": en and zh have a different number of {}");
                    }
                    if (MESSAGE_FORMAT_ARG.matcher(enValue).find() || MESSAGE_FORMAT_ARG.matcher(zhValue).find()) {
                        problems.add(key + ": log key (SLF4J) must use {}, not {0}");
                    }
                } else {
                    if (enValue.contains("{}") || zhValue.contains("{}")) {
                        problems.add(key + ": UI key (MessageFormat) must use {0}, not {}; log keys must contain .log.");
                    }
                    Set<String> enArgs = formatArgs(key, enValue, problems);
                    Set<String> zhArgs = formatArgs(key, zhValue, problems);
                    if (enArgs != null && zhArgs != null && !enArgs.equals(zhArgs)) {
                        problems.add(key + ": en and zh use different placeholders: " + enArgs + " / " + zhArgs);
                    }
                }
            }
        }

        // 1、6：源码
        List<Path> files;
        try (Stream<Path> stream = Files.walk(sourceRoot)) {
            files = stream.filter(p -> p.toString().endsWith(".java")).sorted().toList();
        }
        for (Path file : files) {
            List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
            String relative = sourceRoot.relativize(file).toString();
            // 键引用只在代码中查找，注释（例如本类的说明）中的示例不算
            String content = withoutComments(String.join("\n", lines));
            Matcher usage = KEY_USAGE.matcher(content);
            while (usage.find()) {
                String key = usage.group(2);
                boolean logUsage = "log".equals(usage.group(1));
                if (!allEn.containsKey(key) || !allZh.containsKey(key)) {
                    problems.add(relative + " uses missing key " + key);
                } else if (logUsage != isLogKey(key)) {
                    problems.add(relative + ": key " + key + (logUsage
                            ? " is read with Messages.log but the key does not contain .log."
                            : " is read with Messages.get but the key contains .log. (use Messages.log for log keys)"));
                }
            }
            boolean inBlockComment = false;
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i);
                String trimmed = line.trim();
                if (inBlockComment) {
                    if (trimmed.contains("*/")) {
                        inBlockComment = false;
                    }
                    continue;
                }
                if (trimmed.startsWith("/*")) {
                    inBlockComment = !trimmed.contains("*/");
                    continue;
                }
                if (trimmed.startsWith("//") || trimmed.startsWith("*") || line.contains(IGNORE_MARKER)) {
                    continue;
                }
                String code = stripLineComment(line);
                Matcher literal = STRING_LITERAL.matcher(code);
                while (literal.find()) {
                    if (CJK.matcher(literal.group()).find()) {
                        problems.add(relative + ":" + (i + 1) + " Chinese string literal: " + trimmed);
                        break;
                    }
                }
            }
        }
        return problems;
    }

    static boolean isLogKey(String key) {
        return key.contains(".log.");
    }

    private static Set<String> formatArgs(String key, String pattern, List<String> problems) {
        try {
            new MessageFormat(pattern);
        } catch (IllegalArgumentException e) {
            problems.add(key + " is not a valid MessageFormat: " + pattern);
            return null;
        }
        // MessageFormat 中单个 ' 是转义符，会被吞掉（例如 don't → dont），字面单引号必须写成 ''。
        // '{' 这类引用是合法的转义；判断方法：去掉占位符后，格式化结果里的单引号数应等于 '' 的个数
        String withoutArgs = pattern.replaceAll("\\{\\d+[^}]*}", "");
        try {
            String rendered = new MessageFormat(withoutArgs).format(new Object[0]);
            if (count(rendered, "'") != count(withoutArgs, "''")) {
                problems.add(key + " has an unescaped single quote; write '' in MessageFormat: " + pattern);
            }
        } catch (IllegalArgumentException ignored) {
            // 上面已报告
        }
        Set<String> args = new TreeSet<>();
        Matcher matcher = MESSAGE_FORMAT_ARG.matcher(pattern.replace("''", ""));
        while (matcher.find()) {
            args.add(matcher.group(1));
        }
        return args;
    }

    private static int count(String text, String part) {
        int n = 0;
        for (int i = text.indexOf(part); i >= 0; i = text.indexOf(part, i + part.length())) {
            n++;
        }
        return n;
    }

    /**
     * 去掉 /* *\/ 和 // 注释，保留字符串字面量
     */
    static String withoutComments(String source) {
        StringBuilder out = new StringBuilder(source.length());
        int i = 0;
        int n = source.length();
        while (i < n) {
            char c = source.charAt(i);
            char next = i + 1 < n ? source.charAt(i + 1) : '\0';
            if (c == '"') {
                int end = i + 1;
                while (end < n && source.charAt(end) != '"' && source.charAt(end) != '\n') {
                    end += source.charAt(end) == '\\' ? 2 : 1;
                }
                end = Math.min(end + 1, n);
                out.append(source, i, end);
                i = end;
            } else if (c == '\'') {
                int end = i + 1;
                while (end < n && source.charAt(end) != '\'' && source.charAt(end) != '\n') {
                    end += source.charAt(end) == '\\' ? 2 : 1;
                }
                end = Math.min(end + 1, n);
                out.append(source, i, end);
                i = end;
            } else if (c == '/' && next == '*') {
                int end = source.indexOf("*/", i + 2);
                i = end < 0 ? n : end + 2;
                out.append(' ');
            } else if (c == '/' && next == '/') {
                int end = source.indexOf('\n', i);
                i = end < 0 ? n : end;
            } else {
                out.append(c);
                i++;
            }
        }
        return out.toString();
    }

    /**
     * 去掉行尾 // 注释（忽略字符串中的 //）
     */
    private static String stripLineComment(String line) {
        boolean inString = false;
        for (int i = 0; i < line.length() - 1; i++) {
            char c = line.charAt(i);
            if (c == '\\' && inString) {
                i++;
                continue;
            }
            if (c == '"') {
                inString = !inString;
            } else if (!inString && c == '/' && line.charAt(i + 1) == '/') {
                return line.substring(0, i);
            }
        }
        return line;
    }
}
