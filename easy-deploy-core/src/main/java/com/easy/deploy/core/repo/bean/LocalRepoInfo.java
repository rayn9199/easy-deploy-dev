package com.easy.deploy.core.repo.bean;

import java.util.Objects;

public class LocalRepoInfo {
    private String repoName;
    private String branchName;
    private String type;
    private String username;
    private String password;
    private boolean isEnd;

    public LocalRepoInfo() {
    }

    public LocalRepoInfo(String repoName) {
        this.repoName = repoName;
    }

    public LocalRepoInfo(String repoName, String branchName) {
        this.repoName = repoName;
        this.branchName = branchName;
    }

    public String getRepoName() {
        return repoName;
    }

    public void setRepoName(String repoName) {
        this.repoName = repoName;
    }

    public String getBranchName() {
        return branchName;
    }

    public void setBranchName(String branchName) {
        this.branchName = branchName;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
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

    public boolean isEnd() {
        return isEnd;
    }

    public void setEnd(boolean end) {
        isEnd = end;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        LocalRepoInfo repoInfo = (LocalRepoInfo) o;
        return Objects.equals(repoName, repoInfo.repoName);
    }

    @Override
    public int hashCode() {
        return Objects.hash(repoName);
    }

    public String getRepoInfo() {
        if (repoName == null) {
            return "";
        }
        if (branchName == null) {
            return repoName;
        }
        if (repoName.equals(branchName)) {
            return repoName;
        }
        return repoName + "(" + branchName + ")";
    }
}
