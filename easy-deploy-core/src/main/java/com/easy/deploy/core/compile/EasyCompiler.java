package com.easy.deploy.core.compile;

import com.easy.deploy.core.deploy.executor.EasyFileDeployer;
import com.easy.deploy.core.reader.beans.CommitLogFile;
import com.easy.deploy.core.reader.beans.idea.EasyIdeaConfig;
import com.easy.deploy.core.reader.beans.idea.EasyModuleConfig;
import com.easy.deploy.core.reader.manager.MultiRepoManager;
import com.easy.deploy.core.reader.manager.idea.EasyIdeaProjectConfigManager;
import com.easy.deploy.core.deploy.bean.EasyLogMessage;
import com.easy.deploy.core.global.event.constant.EasyEventConstant;
import com.easy.deploy.core.global.event.notice.EasyNoticeEvent;
import com.easy.deploy.core.global.event.notice.EasyNoticeListener;
import com.easy.deploy.core.global.event.bean.EasyResult;
import com.easy.deploy.util.SpringContextUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;

public class EasyCompiler {

    private static final Logger log = LoggerFactory.getLogger(EasyCompiler.class);
    private static final List<EasyNoticeListener> resultListeners = new ArrayList<>();

    public static void compile(CommitLogFile source) {
        new Thread(() -> {
            MultiRepoManager multiRepoManager = SpringContextUtil.getBean(MultiRepoManager.class);
            EasyIdeaProjectConfigManager easyIdeaProjectConfigManager = SpringContextUtil.getBean(EasyIdeaProjectConfigManager.class);
            String localRepoRoot = multiRepoManager.getCurrentRepo().getRepositoryConfig().getLocalRepoRoot();
            EasyIdeaConfig easyIdeaConfig = easyIdeaProjectConfigManager.getEasyIdeaConfig();
            String localRelPath = source.getLocalRelPath();
            String localAbsPath = source.getLocalAbsPath();
            if (!new File(localAbsPath).exists()) {
                logToUI("文件不存在或已被删除：" + localRelPath);
                log.warn("编译文件不存在：{}", localAbsPath);
                return;
            }

            // 查找文件所属模块，使用模块对应的输出目录和编译参数
            EasyModuleConfig moduleConfig = easyIdeaProjectConfigManager.findModuleConfig(localAbsPath);
            String classOutPutDir;
            String javaVersion;
            String jdkPath;
            if (moduleConfig != null) {
                classOutPutDir = moduleConfig.getClassOutPutDir();
                javaVersion = moduleConfig.getLanguageLevel() != null ? moduleConfig.getLanguageLevel() : easyIdeaConfig.getLanguageLevel();
                jdkPath = easyIdeaConfig.getJdkPath();
                log.info("文件 {} 匹配到模块 {}，输出目录: {}", localAbsPath, moduleConfig.getModuleName(), classOutPutDir);
            } else {
                classOutPutDir = easyIdeaConfig.getClassOutPutDir();
                javaVersion = easyIdeaConfig.getLanguageLevel();
                jdkPath = easyIdeaConfig.getJdkPath();
                log.info("文件 {} 未匹配到模块，使用默认输出目录: {}", localAbsPath, classOutPutDir);
            }

            logToUI("开始编译 " + localRelPath);
            log.info("开始编译文件：{}", localAbsPath);
            try {
                StringBuilder classPath = new StringBuilder();
                classPath.append(".;%JAVA_HOME%\\lib\\dt.jar;%JAVA_HOME%\\lib\\tools.jar;.\\conf;");
                classPath.append(classOutPutDir).append(";");
                classPath.append(localRepoRoot).append("\\lib\\*").append(";");
                if (jdkPath == null) {
                    logToUI("编译失败，IDEA 设置可能不正确，请切换版本后重试！ ");
                    log.error("编译失败：JDK 路径未配置");
                    return;
                }
                classPath.append(jdkPath).append("\\lib\\*").append(";");
                classPath.append(jdkPath).append("\\jre\\lib\\*").append(";");
                String sourceFileAbsPath = localAbsPath.replaceAll("\\\\", "/");
                ProcessBuilder processBuilder = new ProcessBuilder("cmd", "/c", "javac", "-encoding", "UTF-8", "-source", javaVersion, "-target", javaVersion, "-cp", classPath.toString(), "-d", classOutPutDir, sourceFileAbsPath);
                Process process = processBuilder.start();
                BufferedReader reader = new BufferedReader(new InputStreamReader(process.getErrorStream()));
                String line;
                StringBuilder errorMsg = new StringBuilder();
                while ((line = reader.readLine()) != null) {
                    log.debug(line);
                    errorMsg.append(line).append("\n");
                }
                int exitCode = process.waitFor();
                if (exitCode != 0) {
                    logToUI("编译失败！");
                    logToUI(errorMsg.toString());
                    log.error("编译失败：{}", errorMsg.toString());
                    EasyResult result = new EasyResult(EasyEventConstant.EASY_CODE_COMPILE, false);
                    result.setData(source);
                    fireCompileResultEvent(result);
                } else {
                    logToUI("编译成功！");
                    log.info("编译成功：{}", localAbsPath);
                    EasyResult result = new EasyResult(EasyEventConstant.EASY_CODE_COMPILE, true);
                    result.setData(source);
                    fireCompileResultEvent(result);
                }
            } catch (IOException | InterruptedException e) {
                logToUI("编译异常：" + e.getMessage());
                log.error("编译异常", e);
                EasyResult result = new EasyResult(EasyEventConstant.EASY_CODE_COMPILE, false);
                result.setData(source);
                fireCompileResultEvent(result);
            }
        }).start();
    }

    private static void logToUI(String message) {
        EasyResult result = new EasyResult();
        result.setData(message);
        for (EasyNoticeListener listener : resultListeners) {
            listener.onResult(new EasyNoticeEvent(result));
        }
    }

    public static void addResultListener(EasyNoticeListener listener) {
        resultListeners.add(listener);
    }

    private static void fireCompileResultEvent(EasyResult result) {
        for (EasyNoticeListener listener : resultListeners) {
            listener.onResult(new EasyNoticeEvent(result));
        }
    }
}
