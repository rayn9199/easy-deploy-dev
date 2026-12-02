package com.easy.deploy.core.reader.beans.config;

import java.util.Objects;

/**
 * 多仓库支持
 */
public class MultiRepositoryConfig {
    private String repo;
    private String type;
    RepositoryConfig repositoryConfig;

    public String getRepo() {
        return repo;
    }

    public void setRepo(String repo) {
        this.repo = repo;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public RepositoryConfig getRepositoryConfig() {
        return repositoryConfig;
    }

    public void setRepositoryConfig(RepositoryConfig repositoryConfig) {
        this.repositoryConfig = repositoryConfig;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        MultiRepositoryConfig that = (MultiRepositoryConfig) o;
        return Objects.equals(repo, that.repo) && Objects.equals(type, that.type) && Objects.equals(repositoryConfig, that.repositoryConfig);
    }

    @Override
    public int hashCode() {
        return Objects.hash(repo, type, repositoryConfig);
    }
}
