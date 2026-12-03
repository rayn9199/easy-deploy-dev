package com.easy.deploy.core.util;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 操作系统相关的判断与目录约定（Windows / macOS / Linux）
 */
public final class OsUtils {

    private static final String OS_NAME = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);

    private OsUtils() {
    }

    public static boolean isWindows() {
        return OS_NAME.contains("win");
    }

    public static boolean isMac() {
        return OS_NAME.contains("mac") || OS_NAME.contains("darwin");
    }

    public static String userHome() {
        return System.getProperty("user.home");
    }

    /**
     * 可执行文件名，Windows 下追加 .exe
     */
    public static String executable(String name) {
        return isWindows() ? name + ".exe" : name;
    }

    /**
     * JetBrains IDE 配置根目录：
     * Windows: %APPDATA%\JetBrains；macOS: ~/Library/Application Support/JetBrains；Linux: ~/.config/JetBrains
     */
    public static File jetBrainsConfigDir() {
        if (isWindows()) {
            String appData = System.getenv("APPDATA");
            File base = (appData != null && !appData.isBlank())
                    ? new File(appData)
                    : new File(userHome(), "AppData" + File.separator + "Roaming");
            return new File(base, "JetBrains");
        }
        if (isMac()) {
            return new File(userHome(), "Library/Application Support/JetBrains");
        }
        String xdg = System.getenv("XDG_CONFIG_HOME");
        File base = (xdg != null && !xdg.isBlank()) ? new File(xdg) : new File(userHome(), ".config");
        return new File(base, "JetBrains");
    }

    /**
     * 用户级应用数据目录：
     * Windows: %APPDATA%\appName；macOS: ~/Library/Application Support/appName；Linux: ~/.local/share/appName
     */
    public static File userAppDataDir(String appName) {
        if (isWindows()) {
            String appData = System.getenv("APPDATA");
            File base = (appData != null && !appData.isBlank())
                    ? new File(appData)
                    : new File(userHome(), "AppData" + File.separator + "Roaming");
            return new File(base, appName);
        }
        if (isMac()) {
            return new File(userHome(), "Library/Application Support/" + appName);
        }
        String xdg = System.getenv("XDG_DATA_HOME");
        File base = (xdg != null && !xdg.isBlank()) ? new File(xdg) : new File(userHome(), ".local/share");
        return new File(base, appName);
    }

    /**
     * 构造执行一段 shell 命令的进程参数。
     * Windows 用 cmd /c；macOS 用用户的登录 shell（从 Finder/Dock 启动的应用拿不到终端里的 PATH，
     * 登录 shell 会加载 ~/.zprofile 等，Homebrew 安装的 mvn 等命令才能找到）；其他系统用 sh -c。
     */
    public static List<String> shellCommand(String command) {
        List<String> cmd = new ArrayList<>();
        if (isWindows()) {
            cmd.add("cmd");
            cmd.add("/c");
        } else if (isMac()) {
            cmd.add(loginShell());
            cmd.add("-l");
            cmd.add("-c");
        } else {
            cmd.add("sh");
            cmd.add("-c");
        }
        cmd.add(command);
        return cmd;
    }

    private static String loginShell() {
        String shell = System.getenv("SHELL");
        if (shell != null && !shell.isBlank() && new File(shell).canExecute()) {
            return shell;
        }
        return new File("/bin/zsh").canExecute() ? "/bin/zsh" : "/bin/sh";
    }
}
