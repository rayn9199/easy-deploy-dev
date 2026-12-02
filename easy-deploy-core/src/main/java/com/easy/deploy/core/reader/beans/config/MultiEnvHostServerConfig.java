package com.easy.deploy.core.reader.beans.config;

import java.util.List;

/**
 * 服务器多环境支持
 */
public class MultiEnvHostServerConfig {
    public String env;
    List<HostServerConfig> hostServerConfigList;

    public String getEnv() {
        return env;
    }

    public void setEnv(String env) {
        this.env = env;
    }

    public List<HostServerConfig> getHostServerConfigList() {
        return hostServerConfigList;
    }

    public void setHostServerConfigList(List<HostServerConfig> hostServerConfigList) {
        this.hostServerConfigList = hostServerConfigList;
    }

    @Override
    public String toString() {
        return "MultiEnvHostServerConfig{" +
                "env='" + env + '\'' +
                ", hostServerConfigList=" + hostServerConfigList +
                '}';
    }
}
