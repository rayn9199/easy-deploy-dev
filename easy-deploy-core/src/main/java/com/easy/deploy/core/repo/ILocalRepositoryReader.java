package com.easy.deploy.core.repo;

import com.easy.deploy.core.repo.bean.LocalRepoInfo;

public interface ILocalRepositoryReader {
    LocalRepoInfo read(String localDir);
}
