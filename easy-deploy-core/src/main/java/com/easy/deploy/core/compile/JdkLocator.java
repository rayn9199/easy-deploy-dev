package com.easy.deploy.core.compile;

import com.easy.deploy.core.i18n.Messages;

import com.easy.deploy.core.util.OsUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * 查找编译用的 JDK（javac）
 *
 * 顺序：
 * 1. IDEA 中为模块/项目配置的 JDK；
 * 2. macOS：/usr/libexec/java_home -v <语言级别> 找到的 JDK；
 * 3. JAVA_HOME；
 * 4. 运行本程序的 JDK（java.home）；
 * 5. PATH 中的 javac。
 * 语言级别高于 JDK 版本的候选会被跳过（例如模块要求 17，不能用 JDK 8 编译）。
 */
public final class JdkLocator {

    private static final Logger log = LoggerFactory.getLogger(JdkLocator.class);

    private JdkLocator() {
    }

    /**
     * 查找 javac
     *
     * @param preferredJdkHome IDEA 配置的 JDK 目录，可为 null
     * @param languageLevel    语言级别（8、11、17...），可为 null
     * @return javac 的绝对路径；找不到时返回 null
     */
    public static String findJavac(String preferredJdkHome, String languageLevel) {
        int level = parseLevel(languageLevel);
        for (String home : candidates(preferredJdkHome, languageLevel)) {
            File javac = javacOf(home);
            if (javac == null) {
                continue;
            }
            int version = jdkVersion(new File(javac.getParentFile().getParentFile().getAbsolutePath()));
            if (level > 0 && version > 0 && version < level) {
                log.debug(Messages.log("core.jdk.log.skip"), home, version, level);
                continue;
            }
            return javac.getAbsolutePath();
        }
        String fromPath = findOnPath(OsUtils.executable("javac"));
        if (fromPath != null) {
            return fromPath;
        }
        return null;
    }

    private static List<String> candidates(String preferredJdkHome, String languageLevel) {
        List<String> list = new ArrayList<>();
        if (preferredJdkHome != null && !preferredJdkHome.isBlank()) {
            list.add(preferredJdkHome);
        }
        if (OsUtils.isMac() && languageLevel != null && !languageLevel.isBlank()) {
            String macHome = macJavaHome(languageLevel);
            if (macHome != null) {
                list.add(macHome);
            }
        }
        String javaHome = System.getenv("JAVA_HOME");
        if (javaHome != null && !javaHome.isBlank()) {
            list.add(javaHome);
        }
        String runtime = System.getProperty("java.home");
        if (runtime != null) {
            list.add(runtime);
        }
        return list;
    }

    /**
     * JDK 目录下的 javac；兼容 macOS 的 xxx.jdk 包目录（实际 JDK 在 Contents/Home）
     */
    static File javacOf(String home) {
        if (home == null) {
            return null;
        }
        String exe = OsUtils.executable("javac");
        File[] roots = {
                new File(home),
                new File(home, "Contents" + File.separator + "Home")
        };
        for (File root : roots) {
            File javac = new File(root, "bin" + File.separator + exe);
            if (javac.isFile()) {
                return javac;
            }
        }
        return null;
    }

    /**
     * macOS: /usr/libexec/java_home -v 17（8 需要写成 1.8）
     */
    private static String macJavaHome(String languageLevel) {
        File tool = new File("/usr/libexec/java_home");
        if (!tool.canExecute()) {
            return null;
        }
        String version = "8".equals(languageLevel.trim()) ? "1.8" : languageLevel.trim();
        try {
            Process process = new ProcessBuilder(tool.getAbsolutePath(), "-v", version)
                    .redirectErrorStream(true).start();
            String out;
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                out = reader.readLine();
            }
            if (process.waitFor(5, TimeUnit.SECONDS) && process.exitValue() == 0 && out != null) {
                return out.trim();
            }
        } catch (Exception e) {
            log.debug(Messages.log("core.jdk.log.javaHomeFailed"), version, e);
        }
        return null;
    }

    /**
     * 从 JDK 的 release 文件读取主版本号，例如 JAVA_VERSION="1.8.0_301" → 8，"21.0.1" → 21
     */
    static int jdkVersion(File jdkHome) {
        File release = new File(jdkHome, "release");
        if (!release.isFile()) {
            return -1;
        }
        try {
            for (String line : Files.readAllLines(release.toPath(), StandardCharsets.UTF_8)) {
                if (line.startsWith("JAVA_VERSION=")) {
                    String value = line.substring("JAVA_VERSION=".length()).replace("\"", "").trim();
                    return parseLevel(value);
                }
            }
        } catch (Exception e) {
            log.debug(Messages.log("core.jdk.log.releaseFailed"), release, e);
        }
        return -1;
    }

    /**
     * "1.8" / "1.8.0_301" → 8；"17" / "17.0.2" → 17；无法解析返回 -1
     */
    static int parseLevel(String level) {
        if (level == null || level.isBlank()) {
            return -1;
        }
        String value = level.trim();
        if (value.startsWith("1.")) {
            value = value.substring(2);
        }
        int end = 0;
        while (end < value.length() && Character.isDigit(value.charAt(end))) {
            end++;
        }
        if (end == 0) {
            return -1;
        }
        try {
            return Integer.parseInt(value.substring(0, end));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static String findOnPath(String exe) {
        String path = System.getenv("PATH");
        if (path == null) {
            return null;
        }
        for (String dir : path.split(File.pathSeparator)) {
            File file = new File(dir, exe);
            if (file.isFile() && file.canExecute()) {
                return file.getAbsolutePath();
            }
        }
        return null;
    }
}
