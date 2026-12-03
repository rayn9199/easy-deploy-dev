package com.easy.deploy.core.reader.maven;

import com.easy.deploy.core.i18n.Messages;

import com.easy.deploy.core.util.OsUtils;
import com.easy.deploy.core.util.XmlUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.w3c.dom.Element;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * 本机 Maven 环境：本地仓库位置、mvn 可执行文件位置
 */
public final class MavenEnvironment {

    private static final Logger log = LoggerFactory.getLogger(MavenEnvironment.class);

    /**
     * 可通过系统属性指定 mvn 路径，例如 -Deasy.deploy.mvn=/opt/maven/bin/mvn
     */
    public static final String MVN_PROPERTY = "easy.deploy.mvn";

    private MavenEnvironment() {
    }

    /**
     * 本地仓库：-Dmaven.repo.local → ~/.m2/settings.xml 的 localRepository → ~/.m2/repository
     */
    public static File localRepository() {
        String prop = System.getProperty("maven.repo.local");
        if (prop != null && !prop.isBlank()) {
            return new File(prop);
        }
        File settings = new File(OsUtils.userHome(), ".m2" + File.separator + "settings.xml");
        if (settings.isFile()) {
            try {
                Element root = XmlUtils.parse(settings).getDocumentElement();
                String repo = XmlUtils.text(root, "localRepository");
                if (repo != null) {
                    repo = repo.replace("${user.home}", OsUtils.userHome());
                    return new File(repo);
                }
            } catch (Exception e) {
                log.debug(Messages.log("core.maven.log.settingsFailed"), settings, e);
            }
        }
        return new File(OsUtils.userHome(), ".m2" + File.separator + "repository");
    }

    /**
     * 查找 mvn 可执行文件
     *
     * @param projectRoot 项目根目录，存在 Maven Wrapper（mvnw）时优先使用
     * @return 可执行文件的绝对路径；都找不到时返回 "mvn"，交给 shell 在 PATH 中查找
     */
    public static String findMvn(String projectRoot) {
        String prop = System.getProperty(MVN_PROPERTY);
        if (prop != null && !prop.isBlank()) {
            return prop;
        }
        for (File candidate : candidates(projectRoot)) {
            if (candidate.isFile() && (OsUtils.isWindows() || candidate.canExecute())) {
                return candidate.getAbsolutePath();
            }
        }
        return "mvn";
    }

    static List<File> candidates(String projectRoot) {
        List<File> list = new ArrayList<>();
        String mvnName = OsUtils.isWindows() ? "mvn.cmd" : "mvn";
        if (projectRoot != null) {
            File wrapperProps = new File(projectRoot, ".mvn/wrapper/maven-wrapper.properties");
            if (wrapperProps.isFile()) {
                list.add(new File(projectRoot, OsUtils.isWindows() ? "mvnw.cmd" : "mvnw"));
            }
        }
        for (String env : new String[]{"MAVEN_HOME", "M2_HOME"}) {
            String home = System.getenv(env);
            if (home != null && !home.isBlank()) {
                list.add(new File(home, "bin" + File.separator + mvnName));
            }
        }
        String path = System.getenv("PATH");
        if (path != null) {
            for (String dir : path.split(File.pathSeparator)) {
                if (!dir.isBlank()) {
                    list.add(new File(dir, mvnName));
                }
            }
        }
        if (OsUtils.isMac()) {
            // 从 Finder/Dock 启动的应用 PATH 只有 /usr/bin:/bin:/usr/sbin:/sbin，需要补充常见安装位置
            list.add(new File("/opt/homebrew/bin/mvn"));
            list.add(new File("/usr/local/bin/mvn"));
            list.add(new File("/opt/local/bin/mvn"));
            list.add(new File(OsUtils.userHome(), ".sdkman/candidates/maven/current/bin/mvn"));
            list.add(new File("/Applications/IntelliJ IDEA.app/Contents/plugins/maven/lib/maven3/bin/mvn"));
            list.add(new File("/Applications/IntelliJ IDEA CE.app/Contents/plugins/maven/lib/maven3/bin/mvn"));
            list.add(new File("/Applications/IntelliJ IDEA Ultimate.app/Contents/plugins/maven/lib/maven3/bin/mvn"));
        } else if (!OsUtils.isWindows()) {
            list.add(new File("/usr/bin/mvn"));
            list.add(new File("/usr/local/bin/mvn"));
            list.add(new File(OsUtils.userHome(), ".sdkman/candidates/maven/current/bin/mvn"));
        }
        return list;
    }
}
