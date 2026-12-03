package com.easy.deploy.core.deploy.executor;

import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.core.util.AppPaths;
import com.easy.deploy.core.util.OsUtils;

import com.easy.deploy.core.deploy.bean.EasyDeployFile;
import com.easy.deploy.core.deploy.event.EasyDeployEvent;
import com.easy.deploy.core.deploy.event.EasyDeployListener;
import com.easy.deploy.core.reader.beans.config.MultiRepositoryConfig;
import com.easy.deploy.core.reader.manager.MultiRepoManager;
import com.easy.deploy.core.deploy.bean.EasyLogMessage;
import com.easy.deploy.util.SpringContextUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.*;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class ZipFileUploader {

    private static final Logger log = LoggerFactory.getLogger(ZipFileUploader.class);
    private static final ThreadPoolExecutor pool = new ThreadPoolExecutor(5, 10, 10, TimeUnit.SECONDS, new ArrayBlockingQueue<>(20));

    private static final List<EasyDeployListener> messageListeners = new ArrayList<>();
    private static final List<EasyDeployListener> packageSuccessListeners = new ArrayList<>();
    private static final List<EasyDeployListener> packageFailedListeners = new ArrayList<>();

    /**
     * 打包输出根目录（用户桌面下的 easy-deploy-package 目录）
     */
    private static final String PACKAGE_OUTPUT_DIR = AppPaths.resolve("easy-deploy-package").getAbsolutePath();

    /**
     * 临时暂存目录
     */
    private String outputCodeDir;

    public ZipFileUploader(List<EasyDeployFile> easyDeployFileList) {
        super();
    }

    /**
     * 仅打包：将选中的文件按远程目录结构收集到临时目录，再打包成 zip
     *
     * @param easyDeployFileList 待打包文件列表
     * @param selectedHostList   选中的主机列表（仅打包模式下不使用，保留参数兼容）
     * @param hostDeploy         是否热部署（仅打包模式下不使用）
     */
    public void upload(List<EasyDeployFile> easyDeployFileList, List<com.easy.deploy.core.reader.beans.config.HostServerConfig> selectedHostList, boolean hostDeploy) {
        pool.execute(() -> {
            SimpleDateFormat sdf = new SimpleDateFormat("yyyyMMdd-HHmmss");
            String time = sdf.format(new Date());
            try {
                MultiRepoManager multiRepoManager = SpringContextUtil.getBean(MultiRepoManager.class);
                MultiRepositoryConfig currentRepo = multiRepoManager.getCurrentRepo();
                String repoName = "unknown";
                if (currentRepo != null && currentRepo.getRepositoryConfig() != null) {
                    String localRepoRoot = currentRepo.getRepositoryConfig().getLocalRepoRoot();
                    if (localRepoRoot != null) {
                        int lastSep = Math.max(localRepoRoot.lastIndexOf("\\"), localRepoRoot.lastIndexOf("/"));
                        repoName = lastSep >= 0 ? localRepoRoot.substring(lastSep + 1) : localRepoRoot;
                    }
                }

                // 临时暂存目录
                outputCodeDir = PACKAGE_OUTPUT_DIR + File.separator + repoName + "_" + time + "_code";
                File codeDir = new File(outputCodeDir);
                if (!codeDir.exists()) {
                    codeDir.mkdirs();
                }

                fireDeployEvent(Messages.get("zip.start", easyDeployFileList.size()));
                log.info(Messages.log("zip.log.start"), easyDeployFileList.size(), outputCodeDir);

                // 1. 将文件按远程路径结构复制到暂存目录
                int successCount = 0;
                int failCount = 0;
                for (EasyDeployFile file : easyDeployFileList) {
                    boolean copied = copyToStagingDir(file);
                    if (copied) {
                        successCount++;
                    } else {
                        failCount++;
                    }
                }
                fireDeployEvent(Messages.get("zip.collected", successCount, failCount));

                // 2. 输出文件清单
                printFileList();

                // 3. 打包成 zip
                String zipFilePath = PACKAGE_OUTPUT_DIR + File.separator + repoName + "_" + time + ".zip";
                generateDeskFile(zipFilePath);
                zipDirectory(codeDir, zipFilePath);
                fireDeployEvent(Messages.get("zip.done", zipFilePath));
                log.info(Messages.log("zip.log.done"), zipFilePath);

                // 4. 清理临时暂存目录
                deleteCodeDir(codeDir);
                fireDeployEvent(Messages.get("zip.tempCleaned"));

                firePackageSuccessEvent();
            } catch (Exception e) {
                fireDeployEvent(Messages.get("zip.failed", e.getMessage()));
                log.error(Messages.log("zip.log.failed"), e);
                firePackageFailedEvent(e);
            }
        });
    }

    /**
     * 将单个文件按远程路径复制到暂存目录
     */
    private boolean copyToStagingDir(EasyDeployFile file) {
        String localBinaryFileAbsPath = file.getLocalBinaryFileAbsPath();
        String remoteFilePath = file.getRemoteFilePath();
        if (localBinaryFileAbsPath == null || remoteFilePath == null) {
            return false;
        }
        File sourceFile = new File(localBinaryFileAbsPath);
        if (!sourceFile.exists() || !sourceFile.isFile()) {
            fireDeployEvent(Messages.get("zip.fileMissing", localBinaryFileAbsPath));
            log.warn(Messages.log("zip.log.fileMissing"), localBinaryFileAbsPath);
            return false;
        }
        // 远程路径转换为本地路径格式
        String destRelPath = remoteFilePath.replace("/", File.separator);
        File destFile = new File(outputCodeDir + File.separator + destRelPath);
        File destParent = destFile.getParentFile();
        if (destParent != null && !destParent.exists()) {
            destParent.mkdirs();
        }
        try {
            Files.copy(sourceFile.toPath(), destFile.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            fireDeployEvent(Messages.get("zip.fileCollected", remoteFilePath));
            log.debug(Messages.log("zip.log.fileCollected"), localBinaryFileAbsPath, destFile.getAbsolutePath());
            return true;
        } catch (IOException e) {
            fireDeployEvent(Messages.get("zip.fileCollectFailed", remoteFilePath, e.getMessage()));
            log.error(Messages.log("zip.log.fileCollectFailed"), localBinaryFileAbsPath, e);
            return false;
        }
    }

    /**
     * 将目录打包成 zip
     */
    private void zipDirectory(File sourceDir, String zipFilePath) throws IOException {
        try (FileOutputStream fos = new FileOutputStream(zipFilePath);
             BufferedOutputStream bos = new BufferedOutputStream(fos);
             ZipOutputStream zos = new ZipOutputStream(bos)) {
             zipDirectoryRecursive(sourceDir, sourceDir, zos);
        }
        fireDeployEvent(Messages.get("zip.zipCreated", zipFilePath));
    }

    private void zipDirectoryRecursive(File rootDir, File currentDir, ZipOutputStream zos) throws IOException {
        File[] files = currentDir.listFiles();
        if (files == null) {
            return;
        }
        for (File file : files) {
            if (file.isDirectory()) {
                zipDirectoryRecursive(rootDir, file, zos);
            } else {
                String entryName = getRelativePath(rootDir, file).replace(File.separator, "/");
                ZipEntry zipEntry = new ZipEntry(entryName);
                zos.putNextEntry(zipEntry);
                try (FileInputStream fis = new FileInputStream(file);
                     BufferedInputStream bis = new BufferedInputStream(fis)) {
                    byte[] buffer = new byte[4096];
                    int readLen;
                    while ((readLen = bis.read(buffer)) != -1) {
                        zos.write(buffer, 0, readLen);
                    }
                }
                zos.closeEntry();
            }
        }
    }

    private String getRelativePath(File base, File file) {
        return base.toPath().relativize(file.toPath()).toString();
    }

    private void deleteCodeDir() {
        if (outputCodeDir != null) {
            deleteCodeDir(new File(outputCodeDir));
        }
    }

    private boolean deleteCodeDir(File dir) {
        if (dir.isDirectory()) {
            String[] children = dir.list();
            if (children == null) {
                return true;
            }
            //递归删除目录中的子目录下
            for (String child : children) {
                boolean success = deleteCodeDir(new File(dir, child));
                if (!success) {
                    return false;
                }
            }
        }
        // 目录此时为空，可以删除
        return dir.delete();
    }

    public File generateDeskFile(String destFilePath) {
        File file = new File(destFilePath);
        File dir = file.getAbsoluteFile().getParentFile();
        if (dir != null && !dir.exists()) {
            dir.mkdirs();
        }
        return file;
    }

    private void printFileList() {
        fireDeployEvent("--------------------------------------------------------------------------------------------------------------------------------");
        fireDeployEvent(Messages.get("zip.fileList"));
        boolean success = false;
        // Windows 优先用系统 tree 命令；其他系统没有统一的 tree 命令，直接用 Java 输出
        if (OsUtils.isWindows()) {
            try {
                printFileListWithCmd();
                success = true;
            } catch (IOException | InterruptedException e) {
                log.debug(Messages.log("zip.log.treeFailed"), e);
            }
        }
        if (!success) {
            try {
                printFileListWithJava();
            } catch (Exception e) {
                e.printStackTrace();
                fireDeployEvent(Messages.get("zip.fileListFailed"));
            }
        }
    }

    private void printFileListWithCmd() throws IOException, InterruptedException {
        StringBuilder fileTree = new StringBuilder();
        Process exec = new ProcessBuilder("cmd", "/c", "tree", "/f", outputCodeDir).start();
        InputStream inputStream = exec.getInputStream();
        BufferedReader br = new BufferedReader(new InputStreamReader(inputStream, "GBK"));
        String s;
        while ((s = br.readLine()) != null) {
            fileTree.append(s).append("\n");
        }
        exec.waitFor();
        // 输出到控制台
        System.out.println(fileTree);
        fireDeployEvent(fileTree.toString());
    }

    private void printFileListWithJava() {
        StringBuilder tree = new StringBuilder();
        printDirectoryTree(tree, new File(outputCodeDir), "");
        // 输出到控制台
        System.out.println(tree);
        fireDeployEvent(tree.toString());
    }


    public static void printDirectoryTree(StringBuilder tree, File folder, String indent) {
        // 检查是否为目录
        if (!folder.isDirectory()) {
            throw new IllegalArgumentException(Messages.get("zip.dirMissing"));
        }

        // 获取目录下的所有文件和子目录
        File[] files = folder.listFiles();
        if (files == null) {
            return;
        }

        // 遍历打印子目录和文件
        for (int i = 0; i < files.length; i++) {
            if (files[i].isDirectory()) {
                if (i == files.length - 1) {
                    tree.append(indent).append("    └── ").append(files[i].getName()).append("\n");
                    printDirectoryTree(tree, files[i], indent + "     ");
                } else {
                    tree.append(indent).append("    ├── ").append(files[i].getName()).append("\n");
                    printDirectoryTree(tree, files[i], indent + "    │");
                }
            } else {
                if (i == files.length - 1) {
                    tree.append(indent).append("        ").append(files[i].getName()).append("\n");
                } else {
                    tree.append(indent).append("        ").append(files[i].getName()).append("\n");
                }
            }
        }
    }

    private static String getIndentString(int indent) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < indent; i++) {
            sb.append("|   ");
        }
        return sb.toString();
    }

    public static void fireDeployEvent(String message) {
        for (EasyDeployListener listener : messageListeners) {
            EasyLogMessage logMessage = new EasyLogMessage(message);
            listener.onMessage(new EasyDeployEvent(logMessage));
        }
    }

    public static void addMessageListener(EasyDeployListener listener) {
        messageListeners.add(listener);
    }

    public static void addPackageSuccessListener(EasyDeployListener listener) {
        packageSuccessListeners.add(listener);
    }

    public synchronized static void removePackageSuccessListener(EasyDeployListener listener) {
        packageSuccessListeners.remove(listener);
    }

    public synchronized static void firePackageSuccessEvent() {
        List<EasyDeployListener> newList = new ArrayList<>(packageSuccessListeners);
        for (EasyDeployListener listener : newList) {
            listener.onMessage(new EasyDeployEvent(new EasyLogMessage("")));
        }
    }

    public static void addPackageFailedListener(EasyDeployListener listener) {
        packageFailedListeners.add(listener);
    }

    public synchronized static void removePackageFailedListener(EasyDeployListener listener) {
        packageFailedListeners.remove(listener);
    }

    public synchronized static void firePackageFailedEvent(Exception e) {
        List<EasyDeployListener> newList = new ArrayList<>(packageFailedListeners);
        for (EasyDeployListener listener : newList) {
            listener.onMessage(new EasyDeployEvent(new EasyLogMessage(e.getMessage(), false)));
        }
    }
}
