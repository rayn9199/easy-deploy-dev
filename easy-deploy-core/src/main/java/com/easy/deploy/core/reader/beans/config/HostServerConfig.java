package com.easy.deploy.core.reader.beans.config;

import java.util.Objects;

public class HostServerConfig {
    private String env;
    private String ip;
    private String port;
    private String displayName;
    private String username;
    private String password;
    private String baseDir;
    private String backupDir;
    private int id;

    public String getEnv() {
        return env;
    }

    public void setEnv(String env) {
        this.env = env;
    }

    public String getIp() {
        return ip;
    }

    public void setIp(String ip) {
        this.ip = ip;
    }

    public String getPort() {
        return port;
    }

    public void setPort(String port) {
        this.port = port;
    }

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }

    public String getBaseDir() {
        return baseDir;
    }

    public void setBaseDir(String baseDir) {
        this.baseDir = baseDir;
    }

    public String getBackupDir() {
        return backupDir;
    }

    public void setBackupDir(String backupDir) {
        this.backupDir = backupDir;
    }

    public int getId() {
        return id;
    }

    public void setId(int id) {
        this.id = id;
    }

    @Override
    public String toString() {
        return "HostServerConfig{" +
                "ip='" + ip + '\'' +
                ", port='" + port + '\'' +
                ", displayName='" + displayName + '\'' +
                ", username='" + username + '\'' +
                ", baseDir='" + baseDir + '\'' +
                ", backupDir='" + backupDir + '\'' +
                '}';
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        HostServerConfig that = (HostServerConfig) o;
        return ip.equals(that.ip) && port.equals(that.port) && username.equals(that.username);
    }

    @Override
    public int hashCode() {
        return Objects.hash(ip, port, username);
    }
}
