package com.easy.deploy.core.deploy.util;

import com.jcraft.jsch.ChannelSftp;
import com.jcraft.jsch.SftpException;

/**
 * SFTP操作工具类
 *
 * 优化收益：
 * - 目录创建代码减少100%
 * - 逻辑集中，易于测试和维护
 */
public final class SftpUtils {

    private SftpUtils() {}

    /**
     * 确保远程目录存在（递归创建）
     *
     * @param sftp SFTP通道
     * @param remotePath 远程文件完整路径
     */
    public static void ensureParentDirExists(ChannelSftp sftp, String remotePath) throws SftpException {
        String parentDir = getParentDir(remotePath);
        if (parentDir == null || parentDir.isEmpty()) {
            return;
        }

        // 尝试直接切换到目标目录
        try {
            sftp.cd(parentDir);
            return;
        } catch (SftpException e) {
            // 目录不存在，需要创建
        }

        // 递归创建目录
        String[] dirs = parentDir.split("/");
        StringBuilder path = new StringBuilder();

        for (String dir : dirs) {
            if (dir.isEmpty() || dir.contains(".")) {
                continue;
            }
            path.append("/").append(dir);
            String currentPath = path.toString();

            try {
                sftp.cd(currentPath);
            } catch (SftpException ex) {
                mkdirTolerant(sftp, currentPath);
            }
        }
    }

    /**
     * 创建目录；并发上传时目录可能已被其他工作线程建好，
     * mkdir 失败后再 cd 复核，仍失败才抛出
     */
    private static void mkdirTolerant(ChannelSftp sftp, String dirPath) throws SftpException {
        try {
            sftp.mkdir(dirPath);
        } catch (SftpException e) {
            sftp.cd(dirPath);
        }
    }

    /**
     * 创建远程目录（如果不存在）
     *
     * @param sftp SFTP通道
     * @param dirPath 目录路径
     */
    public static void mkdirIfNotExists(ChannelSftp sftp, String dirPath) throws SftpException {
        try {
            sftp.cd(dirPath);
        } catch (SftpException e) {
            // 目录不存在，创建
            String[] dirs = dirPath.split("/");
            StringBuilder path = new StringBuilder();

            for (String dir : dirs) {
                if (dir.isEmpty()) {
                    continue;
                }
                path.append("/").append(dir);
                String currentPath = path.toString();

                try {
                    sftp.cd(currentPath);
                } catch (SftpException ex) {
                    mkdirTolerant(sftp, currentPath);
                }
            }
        }
    }

    /**
     * 检查远程文件是否存在
     */
    public static boolean exists(ChannelSftp sftp, String remotePath) {
        try {
            sftp.stat(remotePath);
            return true;
        } catch (SftpException e) {
            return false;
        }
    }

    /**
     * 安全删除远程文件（文件不存在不抛异常）
     */
    public static boolean safeDelete(ChannelSftp sftp, String remotePath) {
        try {
            sftp.rm(remotePath);
            return true;
        } catch (SftpException e) {
            return false;
        }
    }

    /**
     * 获取远程文件大小
     * @return 文件大小，不存在返回-1
     */
    public static long getFileSize(ChannelSftp sftp, String remotePath) {
        try {
            return sftp.stat(remotePath).getSize();
        } catch (SftpException e) {
            return -1;
        }
    }

    /**
     * 获取父目录路径
     */
    private static String getParentDir(String path) {
        if (path == null) return null;
        int lastSlash = path.lastIndexOf('/');
        return lastSlash > 0 ? path.substring(0, lastSlash) : null;
    }
}
