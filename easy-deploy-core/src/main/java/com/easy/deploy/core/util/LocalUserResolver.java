package com.easy.deploy.core.util;

/**
 * 本地操作系统用户名解析
 * 备份目录等场景需要标识操作人；USERNAME 仅 Windows 有效，需逐级兜底
 */
public class LocalUserResolver {

    private LocalUserResolver() {
    }

    /**
     * 解析当前操作系统用户名：USERNAME(Windows) → USER(Linux/Mac) → user.name → defaultUser
     */
    public static String resolve(String defaultUser) {
        String user = System.getenv("USERNAME");
        if (user == null || user.isBlank()) {
            user = System.getenv("USER");
        }
        if (user == null || user.isBlank()) {
            user = System.getProperty("user.name");
        }
        if (user == null || user.isBlank()) {
            user = defaultUser;
        }
        return user;
    }
}
