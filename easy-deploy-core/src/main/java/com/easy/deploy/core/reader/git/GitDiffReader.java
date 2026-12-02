package com.easy.deploy.core.reader.git;

import com.easy.deploy.core.reader.beans.CommitLogFile;
import com.easy.deploy.core.reader.beans.DiffContent;
import com.easy.deploy.core.reader.beans.config.RepositoryConfig;
import com.easy.deploy.core.reader.interfaces.IDiffReader;
import com.easy.deploy.core.reader.manager.MultiRepoManager;
import com.easy.deploy.core.reader.util.EncodingUtils;
import com.easy.deploy.core.reader.util.PathUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.File;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;

/**
 * Git 代码差异读取器
 *
 * 使用系统 git diff 命令实现代码对比功能
 */
@Component
public class GitDiffReader implements IDiffReader {

    private static final Logger log = LoggerFactory.getLogger(GitDiffReader.class);

    @Autowired
    private MultiRepoManager multiRepoManager;

    /**
     * 用于工厂方法设置 MultiRepoManager
     */
    public void setMultiRepoManager(MultiRepoManager multiRepoManager) {
        this.multiRepoManager = multiRepoManager;
    }

    @Override
    public String getUncommittedDiff(CommitLogFile commitLogFile) {
        RepositoryConfig repositoryConfig = multiRepoManager.getCurrentRepo().getRepositoryConfig();
        String localRepoRoot = repositoryConfig.getLocalRepoRoot();

        // 计算相对路径
        String localAbsPath = commitLogFile.getLocalAbsPath();
        String relativePath = localAbsPath.replace(localRepoRoot + File.separator, "");

        try {
            // 执行 git diff HEAD -- <file>
            ProcessBuilder pb = new ProcessBuilder(
                    "git", "diff", "HEAD", "--", relativePath
            );
            pb.directory(new File(localRepoRoot));
            pb.redirectErrorStream(true);

            Process process = pb.start();
            byte[] bytes = readProcessOutput(process);
            int exitCode = process.waitFor();

            String result = EncodingUtils.toString(bytes, new File(localAbsPath));

            if (exitCode != 0 && result.isEmpty()) {
                return "执行 git diff 失败，退出码：" + exitCode;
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
        RepositoryConfig repositoryConfig = multiRepoManager.getCurrentRepo().getRepositoryConfig();
        String localRepoRoot = repositoryConfig.getLocalRepoRoot();

        // 计算相对路径
        String repoPath = commitLogFile.getRepoAbsPath();
        if (repoPath == null) {
            repoPath = commitLogFile.getLocalAbsPath().replace(localRepoRoot + File.separator, "");
        }
        // 转换为 Unix 风格路径（git 使用/分隔符）
        String relativePath = PathUtils.toUnixPath(repoPath);

        try {
            // 执行 git show <commitId> -- <file>
            ProcessBuilder pb = new ProcessBuilder(
                    "git", "show", "--format=", commitId, "--", relativePath
            );
            pb.directory(new File(localRepoRoot));
            pb.redirectErrorStream(true);

            Process process = pb.start();
            byte[] bytes = readProcessOutput(process);
            int exitCode = process.waitFor();

            String result = EncodingUtils.toString(bytes, new File(localRepoRoot + File.separator + relativePath));

            if (exitCode != 0 && result.isEmpty()) {
                return "执行 git show 失败，退出码：" + exitCode;
            }

            if (result.isEmpty()) {
                return "未找到该文件的差异内容";
            }

            return result;
        } catch (Exception e) {
            System.err.println("获取差异失败：" + e.getMessage());
            return "获取差异失败：" + e.getMessage();
        }
    }

    @Override
    public DiffContent getUncommittedDiffContent(CommitLogFile commitLogFile) {
        RepositoryConfig repositoryConfig = multiRepoManager.getCurrentRepo().getRepositoryConfig();
        String localRepoRoot = repositoryConfig.getLocalRepoRoot();

        String localAbsPath = commitLogFile.getLocalAbsPath();
        String relativePath = localAbsPath.replace(localRepoRoot + File.separator, "");
        // 转换为 Unix 风格路径
        String gitPath = PathUtils.toUnixPath(relativePath);

        DiffContent diffContent = new DiffContent();
        diffContent.setOldTitle("HEAD (仓库版本)");
        diffContent.setNewTitle("工作区 (本地修改)");

        try {
            // 获取 HEAD 版本内容：git show HEAD:<file>
            String oldContent = getFileContent(localRepoRoot, "HEAD:" + gitPath);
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
            System.err.println("获取文件内容失败：" + e.getMessage());
            diffContent.setOldContent("获取文件内容失败：" + e.getMessage());
            diffContent.setNewContent("获取文件内容失败：" + e.getMessage());
        }

        return diffContent;
    }

    @Override
    public DiffContent getCommittedDiffContent(CommitLogFile commitLogFile, String commitId) {
        RepositoryConfig repositoryConfig = multiRepoManager.getCurrentRepo().getRepositoryConfig();
        String localRepoRoot = repositoryConfig.getLocalRepoRoot();

        String repoPath = commitLogFile.getRepoAbsPath();
        if (repoPath == null) {
            repoPath = commitLogFile.getLocalAbsPath().replace(localRepoRoot + File.separator, "");
        }
        // 转换为 Unix 风格路径
        String gitPath = PathUtils.toUnixPath(repoPath);

        DiffContent diffContent = new DiffContent();
        diffContent.setOldTitle(commitId.substring(0, Math.min(7, commitId.length())) + "^ (修改前)");
        diffContent.setNewTitle(commitId.substring(0, Math.min(7, commitId.length())) + " (修改后)");

        try {
            // 获取提交前版本：git show <commitId>^:<file>
            String oldContent = getFileContent(localRepoRoot, commitId + "^:" + gitPath);
            diffContent.setOldContent(oldContent != null ? oldContent : "(新增文件)");

            // 获取提交后版本：git show <commitId>:<file>
            String newContent = getFileContent(localRepoRoot, commitId + ":" + gitPath);
            diffContent.setNewContent(newContent != null ? newContent : "(文件已删除)");

        } catch (Exception e) {
            System.err.println("获取文件内容失败：" + e.getMessage());
            diffContent.setOldContent("获取文件内容失败：" + e.getMessage());
            diffContent.setNewContent("获取文件内容失败：" + e.getMessage());
        }

        return diffContent;
    }

    /**
     * 获取指定版本的文件内容
     *
     * @param localRepoRoot 本地仓库根目录
     * @param ref Git 引用（如 "HEAD:path/to/file" 或 "abc123:path/to/file"）
     * @return 文件内容，如果文件不存在返回 null
     */
    private String getFileContent(String localRepoRoot, String ref) {
        try {
            ProcessBuilder pb = new ProcessBuilder("git", "show", ref);
            pb.directory(new File(localRepoRoot));
            pb.redirectErrorStream(true);

            Process process = pb.start();
            byte[] bytes = readProcessOutput(process);
            int exitCode = process.waitFor();

            if (exitCode != 0) {
                return null;
            }

            return EncodingUtils.toString(bytes, new File(localRepoRoot));
        } catch (Exception e) {
            System.err.println("获取文件内容失败：" + e.getMessage());
            return null;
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
