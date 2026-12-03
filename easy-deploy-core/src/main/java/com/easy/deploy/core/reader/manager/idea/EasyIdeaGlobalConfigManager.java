package com.easy.deploy.core.reader.manager.idea;

import com.easy.deploy.core.i18n.Messages;

import com.easy.deploy.core.reader.beans.idea.EasyIdeaVersion;
import com.easy.deploy.core.reader.idea.EasyIdeaGlobalConfigReader;
import com.easy.deploy.core.reader.manager.db.DBManager;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.DependsOn;
import org.springframework.jdbc.support.rowset.SqlRowSet;
import org.springframework.stereotype.Service;

import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * IDEA全局配置管理器
 * Spring Bean管理
 */
@Service
@DependsOn("easyDatabaseInit")
public class EasyIdeaGlobalConfigManager {

    private static final Logger log = LoggerFactory.getLogger(EasyIdeaGlobalConfigManager.class);

    private final DBManager dbManager;

    private static EasyIdeaGlobalConfigManager instance;

    private Map<String, EasyIdeaVersion> easyIdeaVersionMap;

    private EasyIdeaVersion currentIdeaVersion;

    private Map<String, String> jdkMap = new HashMap<>();

    public EasyIdeaGlobalConfigManager(DBManager dbManager) {
        instance = this;
        this.dbManager = dbManager;
    }

    /**
     * @deprecated 使用Spring依赖注入代替
     */
    @Deprecated
    public static EasyIdeaGlobalConfigManager getInstance() {
        return instance;
    }

    @PostConstruct
    public void init() {
        easyIdeaVersionMap = EasyIdeaGlobalConfigReader.readIdeaVersions();
        String currentVersion = getCurrentVersion();
        if (currentVersion != null && easyIdeaVersionMap.containsKey(currentVersion)) {
            changeCurrentIdeaVersion(easyIdeaVersionMap.get(currentVersion));
            return;
        }
        List<EasyIdeaVersion> ideaVersionList = getIdeaVersionList();
        if (ideaVersionList.isEmpty()) {
            // 没有安装 IDEA 时不影响启动：JDK 改为从 JAVA_HOME / 系统已安装的 JDK 中查找
            log.info(Messages.log("core.idea.log.notInstalled"));
            jdkMap = new HashMap<>();
            return;
        }
        changeCurrentIdeaVersion(ideaVersionList.get(0));

    }

    private String getCurrentVersion() {
        String currentEnv = null;
        try {
            SqlRowSet resultSet = dbManager.query("select current_env from easy_current_env where env_type='idea'");
            while (resultSet.next()) {
                currentEnv = resultSet.getString("current_env");
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return currentEnv;
    }

    public List<EasyIdeaVersion> getIdeaVersionList() {
        ArrayList<EasyIdeaVersion> easyIdeaVersions = new ArrayList<>(easyIdeaVersionMap.values());
        easyIdeaVersions.sort((a, b) -> b.getName().compareTo(a.getName()));
        return easyIdeaVersions;
    }

    public EasyIdeaVersion getCurrentIdeaVersion() {
        return this.currentIdeaVersion;
    }

    public void changeCurrentIdeaVersion(EasyIdeaVersion version) {
        if (version == null) {
            return;
        }
        saveCurrentIdeaVersion(version);
        this.currentIdeaVersion = version;
        jdkMap = EasyIdeaGlobalConfigReader.readJdkMap(this.currentIdeaVersion.getPath());
    }

    public void saveCurrentIdeaVersion(EasyIdeaVersion version) {
        String name = version.getName();
        String currentEnv = null;
        try {
            SqlRowSet resultSet = dbManager.query("select current_env from easy_current_env where env_type='idea'");
            while (resultSet.next()) {
                currentEnv = resultSet.getString("current_env");
            }
            if (!name.equals("currentEnv")) {
                if (currentEnv != null) {
                    dbManager.updateWithParams("update easy_current_env set current_env=? where env_type='idea'", name);
                } else {
                    dbManager.updateWithParams("insert into easy_current_env(current_env, env_type) values (?,'idea')", name);
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public Map<String, String> getJdkMap() {
        return jdkMap;
    }
}
