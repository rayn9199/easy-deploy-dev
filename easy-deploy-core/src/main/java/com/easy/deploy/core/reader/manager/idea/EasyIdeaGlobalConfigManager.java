package com.easy.deploy.core.reader.manager.idea;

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
        boolean success = false;
        if (currentVersion != null) {
            try {
                changeCurrentIdeaVersion(easyIdeaVersionMap.get(currentVersion));
                success = true;
            } catch (Exception e) {
                System.out.println(e);
            }

        }
        if (!success) {
            List<EasyIdeaVersion> ideaVersionList = getIdeaVersionList();
            changeCurrentIdeaVersion(easyIdeaVersionMap.get(ideaVersionList.get(0).getName()));
        }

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
                    dbManager.update("update easy_current_env set current_env='" + name + "' where env_type='idea'");
                } else {
                    dbManager.update("insert into easy_current_env(current_env, env_type) values ('" + name + "','idea')");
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
