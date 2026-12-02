package com.easy.deploy.core.deploy.transform;

import com.easy.deploy.core.deploy.bean.EasyDeployFile;
import com.easy.deploy.core.reader.beans.CommitLogFile;
import com.easy.deploy.core.reader.beans.config.MultiRepositoryConfig;
import com.easy.deploy.core.reader.beans.idea.EasyIdeaConfig;
import com.easy.deploy.core.reader.beans.idea.EasyModuleConfig;
import com.easy.deploy.core.reader.manager.MultiRepoManager;
import com.easy.deploy.core.reader.manager.idea.EasyIdeaProjectConfigManager;
import com.easy.deploy.util.SpringContextUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;

public class DeployFileTransformer {

    private static final Logger log = LoggerFactory.getLogger(DeployFileTransformer.class);

    public static void fillDeployInfo(List<CommitLogFile> commitLogFileList) {
        EasyIdeaProjectConfigManager easyIdeaProjectConfigManager = SpringContextUtil.getBean(EasyIdeaProjectConfigManager.class);
        EasyIdeaConfig easyIdeaConfig = easyIdeaProjectConfigManager.getEasyIdeaConfig();
        for (CommitLogFile logFile : commitLogFileList) {
            List<EasyDeployFile> easyDeployFileList = new ArrayList<>();
            EasyDeployFile easyDeployFile = new EasyDeployFile();
            fillBinaryProp(logFile, easyDeployFile, easyIdeaConfig, easyIdeaProjectConfigManager);
            easyDeployFileList.add(easyDeployFile);
            long localBinaryLastModifyTime = easyDeployFile.getLocalBinaryLastModifyTime();
            boolean compiled = logFile.getLastModifyTime() > 0 && localBinaryLastModifyTime >= logFile.getLastModifyTime();
            logFile.setCompiled(compiled);
            List<EasyDeployFile> innerClassList = queryInnerClass(easyDeployFile);
            easyDeployFileList.addAll(innerClassList);
            logFile.setEasyDeployFileList(easyDeployFileList);
        }
    }

    private static void fillBinaryProp(CommitLogFile logFile, EasyDeployFile easyDeployFile, EasyIdeaConfig easyIdeaConfig, EasyIdeaProjectConfigManager easyIdeaProjectConfigManager) {
        String sourceFilePath = logFile.getLocalAbsPath();
        MultiRepoManager multiRepoManager = SpringContextUtil.getBean(MultiRepoManager.class);
        MultiRepositoryConfig currentRepo = multiRepoManager.getCurrentRepo();
        String localRepoRoot = currentRepo.getRepositoryConfig().getLocalRepoRoot();

        // 查找当前文件所属的模块配置
        EasyModuleConfig moduleConfig = easyIdeaProjectConfigManager.findModuleConfig(sourceFilePath);

        if (!"java".equalsIgnoreCase(logFile.getExtension())) {
            easyDeployFile.setLocalBinaryFileAbsPath(sourceFilePath);
            easyDeployFile.setBinaryExists(true);
            easyDeployFile.setLocalBinaryLastModifyTime(logFile.getLastModifyTime());

            // 计算远程相对路径
            String remoteRelativePath;
            if (moduleConfig != null && moduleConfig.getSourceDir() != null) {
                // 多模块：用模块的 sourceDir 计算相对路径
                String sourceReg = Matcher.quoteReplacement(moduleConfig.getSourceDir() + File.separator);
                remoteRelativePath = sourceFilePath.replaceAll(sourceReg, "");
            } else {
                // 单模块兼容：先尝试去掉 localRepoRoot/src/，再去掉 localRepoRoot/
                String sourceRegWithSrc = Matcher.quoteReplacement(localRepoRoot + File.separator + "src" + File.separator);
                String sourceReg = Matcher.quoteReplacement(localRepoRoot + File.separator);
                remoteRelativePath = sourceFilePath.replaceAll(sourceRegWithSrc, "").replaceAll(sourceReg, "");
            }
            easyDeployFile.setRemoteFilePath(remoteRelativePath.replaceAll(Matcher.quoteReplacement(File.separator), "/"));

        } else {
            // Java 文件：用模块的 sourceDir 和 classOutPutDir 转换为 .class 路径
            String sourcePath;
            String classOutPutDir;
            if (moduleConfig != null) {
                // 多模块：使用匹配到的模块配置
                sourcePath = moduleConfig.getSourceDir();
                classOutPutDir = moduleConfig.getClassOutPutDir();
            } else {
                // 单模块兼容：使用顶层配置
                sourcePath = easyIdeaConfig.getSourceDir() == null ? (localRepoRoot + File.separator + "src") : easyIdeaConfig.getSourceDir();
                classOutPutDir = easyIdeaConfig.getClassOutPutDir();
            }

            String sourceReg = Matcher.quoteReplacement(sourcePath + File.separator);
            String binaryReg = Matcher.quoteReplacement(classOutPutDir + File.separator);
            String binaryFilePath = sourceFilePath.replaceAll(sourceReg, binaryReg);
            binaryFilePath = binaryFilePath.substring(0, binaryFilePath.lastIndexOf(".")) + ".class";
            easyDeployFile.setLocalBinaryFileAbsPath(binaryFilePath);
            File file = new File(binaryFilePath);
            easyDeployFile.setBinaryExists(file.exists());
            easyDeployFile.setLocalBinaryLastModifyTime(file.lastModified());
            String remotePathWithLocalPath = sourceFilePath.replaceAll(sourceReg, "");
            String remoteFilePath = remotePathWithLocalPath.substring(0, remotePathWithLocalPath.lastIndexOf(".")) + ".class";
            easyDeployFile.setRemoteFilePath(remoteFilePath.replaceAll(Matcher.quoteReplacement(File.separator), "/"));
        }
        easyDeployFile.setAction(logFile.getAction());
    }

    private static List<EasyDeployFile> queryInnerClass(EasyDeployFile easyDeployFile) {
        List<EasyDeployFile> innerClassList = new ArrayList<>();
        String localBinaryFileAbsPath = easyDeployFile.getLocalBinaryFileAbsPath();
        if (!localBinaryFileAbsPath.endsWith(".class")) {
            return innerClassList;
        }
        File file = new File(localBinaryFileAbsPath);
        File binaryDir = file.getParentFile();
        String binaryFormat = "class";
        String binaryFileName = localBinaryFileAbsPath.substring(localBinaryFileAbsPath.lastIndexOf("\\") + 1, localBinaryFileAbsPath.lastIndexOf("."));
        String remoteFilePath = easyDeployFile.getRemoteFilePath();
        int lastIndex = remoteFilePath.lastIndexOf("/");
        if (lastIndex == -1) {
            return innerClassList;
        }
        String remoteDir = remoteFilePath.substring(0, lastIndex);

        if (binaryDir.isDirectory()) {
            // 查找目录下所有文件
            String[] dirFiles = binaryDir.list();
            if (dirFiles == null) {
                log.debug("目录 {} 下未找到 {} 文件", binaryDir, binaryFormat);
                return innerClassList;
            }
            for (String dirFile : dirFiles) {
                // 如果文件名与要发布的文件名一致或者文件名为要发布文件的内部类名，加入到待发布列表
                if (dirFile.equals(binaryFileName + binaryFormat) || (dirFile.startsWith(binaryFileName + "$"))) {
                    File innerFile = new File(dirFile);
                    EasyDeployFile innerDeployFile = new EasyDeployFile();
                    innerDeployFile.setAction(easyDeployFile.getAction());
                    innerDeployFile.setLocalBinaryFileAbsPath(binaryDir + "\\" + dirFile);
                    innerDeployFile.setBinaryExists(true);
                    innerDeployFile.setRemoteFilePath(remoteDir + "/" + innerFile.getName());
                    innerClassList.add(innerDeployFile);
                }
            }
        }
        return innerClassList;
    }

}
