package com.easy.deploy.core.util;

import java.io.File;
import java.nio.file.Files;

/**
 * 应用数据目录（setting.db、logs、打包输出、缓存）
 *
 * 规则：
 * 1. 指定了系统属性 easy.deploy.home 时使用该目录；
 * 2. 否则当前工作目录可写时使用工作目录（与旧版本行为一致，已有的 setting.db 不受影响）；
 * 3. 否则（例如 macOS 从 Finder 启动 .app 时工作目录是只读的 /）使用用户数据目录：
 *    macOS ~/Library/Application Support/EasyDeploy，Windows %APPDATA%\EasyDeploy，Linux ~/.local/share/EasyDeploy。
 */
public final class AppPaths {

    public static final String HOME_PROPERTY = "easy.deploy.home";
    private static final String APP_NAME = "EasyDeploy";

    private static volatile File dataDir;
    private static volatile boolean relocated;

    private AppPaths() {
    }

    public static File dataDir() {
        if (dataDir == null) {
            synchronized (AppPaths.class) {
                if (dataDir == null) {
                    dataDir = decideDataDir();
                }
            }
        }
        return dataDir;
    }

    private static File decideDataDir() {
        String home = System.getProperty(HOME_PROPERTY);
        if (home != null && !home.isBlank()) {
            File dir = new File(home).getAbsoluteFile();
            dir.mkdirs();
            relocated = true;
            return dir;
        }
        File cwd = new File(System.getProperty("user.dir", ".")).getAbsoluteFile();
        boolean rootDir = cwd.getParentFile() == null;
        if (!rootDir && Files.isWritable(cwd.toPath())) {
            return cwd;
        }
        File dir = OsUtils.userAppDataDir(APP_NAME);
        dir.mkdirs();
        relocated = true;
        return dir;
    }

    public static File resolve(String name) {
        return new File(dataDir(), name);
    }

    /**
     * 缓存目录（Maven classpath 缓存等）
     */
    public static File cacheDir() {
        File dir = resolve(".easy-deploy-cache");
        dir.mkdirs();
        return dir;
    }

    /**
     * 在 Spring 启动前调用：数据目录不是工作目录时，把数据库和日志指到数据目录。
     * 用户通过系统属性或命令行显式配置的值优先。
     */
    public static void applySpringDefaults(String logFileName) {
        File dir = dataDir();
        if (!relocated) {
            return;
        }
        if (System.getProperty("spring.datasource.url") == null) {
            System.setProperty("spring.datasource.url",
                    "jdbc:sqlite:" + new File(dir, "setting.db").getAbsolutePath());
        }
        if (System.getProperty("logging.file.name") == null) {
            System.setProperty("logging.file.name",
                    new File(dir, "logs" + File.separator + logFileName).getAbsolutePath());
        }
    }
}
