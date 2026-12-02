package com.easy.deploy.core.reader.svn;

import com.easy.deploy.core.reader.beans.CommitLogFile;
import com.easy.deploy.core.reader.beans.DiffContent;
import com.easy.deploy.core.reader.beans.config.RepositoryConfig;
import com.easy.deploy.core.reader.interfaces.IDiffReader;
import com.easy.deploy.core.reader.manager.MultiRepoManager;
import com.easy.deploy.core.reader.util.EncodingUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;

/**
 * SVN 代码差异读取器
 *
 * 使用系统 svn diff 命令实现代码对比功能
 */
public class SVNDiffReader implements IDiffReader {

    private static final Logger log = LoggerFactory.getLogger(SVNDiffReader.class);

    private final MultiRepoManager multiRepoManager;

    public SVNDiffReader(MultiRepoManager multiRepoManager) {
        this.multiRepoManager = multiRepoManager;
    }

    @Override
    public String getUncommittedDiff(CommitLogFile commitLogFile) {
        RepositoryConfig repoConfig = multiRepoManager.getCurrentRepo().getRepositoryConfig();
        String localRepoRoot = repoConfig.getLocalRepoRoot();
        String localAbsPath = commitLogFile.getLocalAbsPath();

        try {
            // 执行 svn diff <file>
            ProcessBuilder pb = new ProcessBuilder(
                    "svn", "diff", localAbsPath
            );
            pb.directory(new File(localRepoRoot));
            pb.redirectErrorStream(true);

            Process process = pb.start();
            byte[] bytes = readProcessOutput(process);
            int exitCode = process.waitFor();

            String result = EncodingUtils.toString(bytes, new File(localAbsPath));

            if (exitCode != 0 && result.isEmpty()) {
                return "执行 svn diff 失败，退出码：" + exitCode;
            }

            if (result.isEmpty()) {
                return "文件没有修改";
            }

            return result;
        } catch (Exception e) {
            log.error("获取差异失败：{}", e.getMessage(), e);
            return "获取差异失败：" + e.getMessage();
        }
    }

    @Override
    public String getCommittedDiff(CommitLogFile commitLogFile, String commitId) {
        RepositoryConfig repoConfig = multiRepoManager.getCurrentRepo().getRepositoryConfig();
        String localRepoRoot = repoConfig.getLocalRepoRoot();
        String localAbsPath = commitLogFile.getLocalAbsPath();

        try {
            // 解析版本号
            long revision;
            try {
                revision = Long.parseLong(commitId);
            } catch (NumberFormatException e) {
                return "无效的版本号：" + commitId;
            }

            // 执行 svn diff -c <revision> <file>
            // -c 表示查看指定版本的变更
            ProcessBuilder pb = new ProcessBuilder(
                    "svn", "diff", "-c", String.valueOf(revision), localAbsPath
            );
            pb.directory(new File(localRepoRoot));
            pb.redirectErrorStream(true);

            Process process = pb.start();
            byte[] bytes = readProcessOutput(process);
            int exitCode = process.waitFor();

            String result = EncodingUtils.toString(bytes, new File(localRepoRoot + File.separator + localAbsPath));

            if (exitCode != 0 && result.isEmpty()) {
                // 如果文件不存在本地，尝试使用仓库路径
                String repoPath = commitLogFile.getRepoAbsPath();
                if (repoPath != null) {
                    return getCommittedDiffByRepoPath(repoPath, revision, localRepoRoot);
                }
                return "执行 svn diff 失败，退出码：" + exitCode;
            }

            if (result.isEmpty()) {
                return "未找到该文件的差异内容";
            }

            return result;
        } catch (Exception e) {
            log.error("获取差异失败：{}", e.getMessage(), e);
            return "获取差异失败：" + e.getMessage();
        }
    }

    @Override
    public DiffContent getUncommittedDiffContent(CommitLogFile commitLogFile) {
        RepositoryConfig repoConfig = multiRepoManager.getCurrentRepo().getRepositoryConfig();
        String localRepoRoot = repoConfig.getLocalRepoRoot();
        String localAbsPath = commitLogFile.getLocalAbsPath();

        DiffContent diffContent = new DiffContent();
        diffContent.setOldTitle("BASE (仓库版本)");
        diffContent.setNewTitle("工作区 (本地修改)");

        try {
            // 获取 BASE 版本内容：svn cat <file>
            String oldContent = getSvnFileContent(localAbsPath, "BASE", localRepoRoot);
            diffContent.setOldContent(oldContent != null ? oldContent : "(文件不存在)");

            // 获取工作区版本内容：直接读取本地文件
            File localFile = new File(localAbsPath);
            if (localFile.exists()) {
                byte[] bytes = Files.readAllBytes(localFile.toPath());
                String newContent = EncodingUtils.toString(bytes, localFile);
                diffContent.setNewContent(newContent);
            } else {
                diffContent.setNewContent("(文件已删除)");
            }

        } catch (Exception e) {
            log.error("获取文件内容失败：{}", e.getMessage(), e);
            diffContent.setOldContent("获取文件内容失败：" + e.getMessage());
            diffContent.setNewContent("获取文件内容失败：" + e.getMessage());
        }

        return diffContent;
    }

    @Override
    public DiffContent getCommittedDiffContent(CommitLogFile commitLogFile, String commitId) {
        RepositoryConfig repoConfig = multiRepoManager.getCurrentRepo().getRepositoryConfig();
        String localRepoRoot = repoConfig.getLocalRepoRoot();
        String localAbsPath = commitLogFile.getLocalAbsPath();

        long revision;
        try {
            revision = Long.parseLong(commitId);
        } catch (NumberFormatException e) {
            DiffContent diffContent = new DiffContent();
            diffContent.setOldContent("无效的版本号：" + commitId);
            diffContent.setNewContent("无效的版本号：" + commitId);
            return diffContent;
        }

        DiffContent diffContent = new DiffContent();
        diffContent.setOldTitle("r" + (revision - 1) + " (修改前)");
        diffContent.setNewTitle("r" + revision + " (修改后)");

        try {
            // 获取提交前版本：svn cat -r <revision-1> <file>
            String oldContent = getSvnFileContent(localAbsPath, String.valueOf(revision - 1), localRepoRoot);
            diffContent.setOldContent(oldContent != null ? oldContent : "(新增文件)");

            // 获取提交后版本：svn cat -r <revision> <file>
            String newContent = getSvnFileContent(localAbsPath, String.valueOf(revision), localRepoRoot);
            diffContent.setNewContent(newContent != null ? newContent : "(文件已删除)");

        } catch (Exception e) {
            log.error("获取文件内容失败：{}", e.getMessage(), e);
            diffContent.setOldContent("获取文件内容失败：" + e.getMessage());
            diffContent.setNewContent("获取文件内容失败：" + e.getMessage());
        }

        return diffContent;
    }

    /**
     * 获取 SVN 指定版本的文件内容
     *
     * @param filePath 文件路径
     * @param revision 版本号（如 "BASE"、"HEAD"、"123"）
     * @param localRepoRoot 本地仓库根目录
     * @return 文件内容，如果文件不存在返回 null
     */
    private String getSvnFileContent(String filePath, String revision, String localRepoRoot) {
        try {
            ProcessBuilder pb = new ProcessBuilder("svn", "cat", "-r", revision, filePath);
            pb.directory(new File(localRepoRoot));
            pb.redirectErrorStream(true);

            Process process = pb.start();
            byte[] bytes = readProcessOutput(process);
            int exitCode = process.waitFor();

            if (exitCode != 0) {
                return null;
            }

            return EncodingUtils.toString(bytes, new File(filePath));
        } catch (Exception e) {
            log.error("获取文件内容失败：{}", e.getMessage(), e);
            return null;
        }
    }

    /**
     * 通过仓库路径获取已提交的差异
     */
    private String getCommittedDiffByRepoPath(String repoPath, long revision, String localRepoRoot) {
        try {
            // 执行 svn diff -c <revision> <repoPath>
            ProcessBuilder pb = new ProcessBuilder(
                    "svn", "diff", "-c", String.valueOf(revision), repoPath
            );
            pb.directory(new File(localRepoRoot));
            pb.redirectErrorStream(true);

            Process process = pb.start();
            byte[] bytes = readProcessOutput(process);
            int exitCode = process.waitFor();

            String result = EncodingUtils.toString(bytes, new File(repoPath));

            if (exitCode != 0 && result.isEmpty()) {
                return "执行 svn diff 失败，退出码：" + exitCode;
            }

            if (result.isEmpty()) {
                return "未找到该文件的差异内容";
            }

            return result;
        } catch (Exception e) {
            log.error("获取差异失败：{}", e.getMessage(), e);
            return "获取差异失败：" + e.getMessage();
        }
    }

    /**
     * 读取进程输出（原始字节），由 EncodingUtils 判断编码并转换为字符串
     */
    private byte[] readProcessOutput(Process process) throws Exception {
        try (InputStream in = process.getInputStream(); ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int len;
            while ((len = in.read(buffer)) != -1) {
                baos.write(buffer, 0, len);
            }
            return baos.toByteArray();
        }
    }
}
