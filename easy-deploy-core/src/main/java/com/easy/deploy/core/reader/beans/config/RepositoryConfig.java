package com.easy.deploy.core.reader.beans.config;

import java.util.Objects;

public class RepositoryConfig {
    /**
     * 本地仓库根目录，一般是项目根目录
     */
    private String localRepoRoot;

    /**
     * 用户名
     */
    private String username;

    /**
     * 密码
     */
    private String password;

    public String getLocalRepoRoot() {
        return localRepoRoot;
    }

    public void setLocalRepoRoot(String localRepoRoot) {
        this.localRepoRoot = localRepoRoot;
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

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        RepositoryConfig that = (RepositoryConfig) o;
        return Objects.equals(localRepoRoot, that.localRepoRoot) && Objects.equals(username, that.username) && Objects.equals(password, that.password);
    }

    @Override
    public int hashCode() {
        return Objects.hash(localRepoRoot, username, password);
    }
}
