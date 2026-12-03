package com.easy.deploy.core.deploy.transform;

import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.core.deploy.bean.EasyDeployFile;
import com.easy.deploy.core.reader.beans.CommitLogFile;
import com.easy.deploy.core.reader.beans.config.MultiRepositoryConfig;
import com.easy.deploy.core.reader.beans.idea.EasyIdeaConfig;
import com.easy.deploy.core.reader.beans.idea.EasyModuleConfig;
import com.easy.deploy.core.reader.beans.idea.ModuleFileLocation;
import com.easy.deploy.core.reader.manager.MultiRepoManager;
import com.easy.deploy.core.reader.manager.idea.EasyIdeaProjectConfigManager;
import com.easy.deploy.util.SpringContextUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * 把仓库中变更的文件转换为待发布的文件（本地文件 + 远程相对路径）
 *
 * 远程相对路径规则（相对服务器的“项目根目录”）：
 * - 源码目录下的 .java：输出目录中对应的 .class（含内部类），路径为包路径，例如 com/a/Foo.class；
 * - 源码目录或资源目录下的其他文件：相对该目录的路径，例如 mapper/UserMapper.xml；
 * - web 目录（src/main/webapp）下的文件：相对 web 目录的路径，例如 WEB-INF/web.xml、js/app.js；
 * - 不在任何模块目录下的文件：去掉 仓库根目录/src/ 或 仓库根目录/ 前缀后的路径。
 */
public class DeployFileTransformer {

    private static final Logger log = LoggerFactory.getLogger(DeployFileTransformer.class);

    public static void fillDeployInfo(List<CommitLogFile> commitLogFileList) {
        EasyIdeaProjectConfigManager configManager = SpringContextUtil.getBean(EasyIdeaProjectConfigManager.class);
        MultiRepoManager multiRepoManager = SpringContextUtil.getBean(MultiRepoManager.class);
        MultiRepositoryConfig currentRepo = multiRepoManager.getCurrentRepo();
        String localRepoRoot = currentRepo.getRepositoryConfig().getLocalRepoRoot();
        EasyIdeaConfig easyIdeaConfig = configManager.getEasyIdeaConfig();
        List<EasyModuleConfig> modules = easyIdeaConfig == null ? null : easyIdeaConfig.getModuleConfigList();
        for (CommitLogFile logFile : commitLogFileList) {
            List<EasyDeployFile> easyDeployFileList = transform(logFile, modules, localRepoRoot);
            EasyDeployFile main = easyDeployFileList.get(0);
            long localBinaryLastModifyTime = main.getLocalBinaryLastModifyTime();
            boolean compiled = logFile.getLastModifyTime() > 0 && localBinaryLastModifyTime >= logFile.getLastModifyTime();
            logFile.setCompiled(compiled);
            logFile.setEasyDeployFileList(easyDeployFileList);
        }
    }

    /**
     * 转换单个文件；第一个元素是主文件，Java 文件后面跟着它的内部类
     */
    public static List<EasyDeployFile> transform(CommitLogFile logFile, List<EasyModuleConfig> modules, String localRepoRoot) {
        List<EasyDeployFile> result = new ArrayList<>();
        String sourceFilePath = logFile.getLocalAbsPath();
        ModuleFileLocation location = EasyIdeaProjectConfigManager.locate(modules, sourceFilePath);
        EasyDeployFile deployFile = new EasyDeployFile();
        deployFile.setAction(logFile.getAction());
        result.add(deployFile);

        boolean javaSource = "java".equalsIgnoreCase(logFile.getExtension())
                && location != null && location.getKind() == ModuleFileLocation.Kind.SOURCE;
        if (!javaSource) {
            deployFile.setLocalBinaryFileAbsPath(sourceFilePath);
            deployFile.setBinaryExists(true);
            deployFile.setLocalBinaryLastModifyTime(logFile.getLastModifyTime());
            String remote = location != null
                    ? location.getRelativePath()
                    : fallbackRelativePath(sourceFilePath, localRepoRoot);
            deployFile.setRemoteFilePath(remote);
            if (location == null) {
                log.debug(Messages.log("deploy.log.outsideModule"), sourceFilePath, remote);
            }
            return result;
        }

        // Java 源码 → 输出目录中的 .class
        String relative = location.getRelativePath();
        String classRelative = relative.substring(0, relative.lastIndexOf('.')) + ".class";
        String outputDir = location.getModule().getClassOutPutDir();
        File classFile = new File(outputDir, classRelative.replace('/', File.separatorChar));
        deployFile.setLocalBinaryFileAbsPath(classFile.getAbsolutePath());
        deployFile.setBinaryExists(classFile.exists());
        deployFile.setLocalBinaryLastModifyTime(classFile.lastModified());
        deployFile.setRemoteFilePath(classRelative);
        result.addAll(queryInnerClass(deployFile));
        return result;
    }

    /**
     * 不在任何模块目录下的文件：先去掉 仓库根目录/src/，再去掉 仓库根目录/
     */
    static String fallbackRelativePath(String filePath, String localRepoRoot) {
        String path = filePath.replace('\\', '/');
        String root = localRepoRoot == null ? "" : localRepoRoot.replace('\\', '/');
        if (!root.isEmpty() && !root.endsWith("/")) {
            root = root + "/";
        }
        if (!root.isEmpty() && path.startsWith(root + "src/")) {
            return path.substring((root + "src/").length());
        }
        if (!root.isEmpty() && path.startsWith(root)) {
            return path.substring(root.length());
        }
        return path;
    }

    /**
     * 查找内部类和匿名类：Foo$Bar.class、Foo$1.class
     */
    private static List<EasyDeployFile> queryInnerClass(EasyDeployFile easyDeployFile) {
        List<EasyDeployFile> innerClassList = new ArrayList<>();
        String localBinaryFileAbsPath = easyDeployFile.getLocalBinaryFileAbsPath();
        if (!localBinaryFileAbsPath.endsWith(".class")) {
            return innerClassList;
        }
        File file = new File(localBinaryFileAbsPath);
        File binaryDir = file.getParentFile();
        String fileName = file.getName();
        String binaryFileName = fileName.substring(0, fileName.length() - ".class".length());
        String remoteFilePath = easyDeployFile.getRemoteFilePath();
        int lastIndex = remoteFilePath.lastIndexOf('/');
        String remoteDir = lastIndex == -1 ? "" : remoteFilePath.substring(0, lastIndex + 1);
        String[] dirFiles = binaryDir == null ? null : binaryDir.list();
        if (dirFiles == null) {
            return innerClassList;
        }
        for (String dirFile : dirFiles) {
            if (dirFile.startsWith(binaryFileName + "$") && dirFile.endsWith(".class")) {
                EasyDeployFile innerDeployFile = new EasyDeployFile();
                innerDeployFile.setAction(easyDeployFile.getAction());
                File inner = new File(binaryDir, dirFile);
                innerDeployFile.setLocalBinaryFileAbsPath(inner.getAbsolutePath());
                innerDeployFile.setBinaryExists(true);
                innerDeployFile.setLocalBinaryLastModifyTime(inner.lastModified());
                innerDeployFile.setRemoteFilePath(remoteDir + dirFile);
                innerClassList.add(innerDeployFile);
            }
        }
        return innerClassList;
    }

}
