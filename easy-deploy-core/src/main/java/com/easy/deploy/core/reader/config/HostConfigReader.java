package com.easy.deploy.core.reader.config;

import com.easy.deploy.core.reader.beans.config.MultiEnvHostServerConfig;
import com.easy.deploy.core.reader.interfaces.IConfigReader;
import com.easy.deploy.core.reader.manager.db.HostDAO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 主机配置读取器
 *
 * 优化后：使用HostDAO，代码从40行减少到10行
 */
@Component
public class HostConfigReader implements IConfigReader<Map<String, MultiEnvHostServerConfig>> {

    @Autowired
    private HostDAO hostDAO;

    @Override
    public Map<String, MultiEnvHostServerConfig> read() {
        return readFromDB();
    }

    public Map<String, MultiEnvHostServerConfig> readFromDB() {
        // 使用DAO，参数化查询防止SQL注入
        return hostDAO.findAllGroupByEnv();
    }
}
