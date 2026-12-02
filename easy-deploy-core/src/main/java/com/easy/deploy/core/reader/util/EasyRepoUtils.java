package com.easy.deploy.core.reader.util;

import com.easy.deploy.core.reader.constant.EasyRepoConstant;

import java.io.File;

public class EasyRepoUtils {

    /**
     * 查看当前仓库类型 git or svn
     */
    public static String repoType(String localRepoDir) {
        String currentRepoType = EasyRepoConstant.REPO_TYPE_NONE;
        File file = new File(localRepoDir);
        if (!file.exists() || file.isFile()) {
            return currentRepoType;
        }
        File[] files = file.listFiles();
        if (files == null) {
            return currentRepoType;
        }
        long currentModifyTime = 0;
        for (File subFile : files) {
            if (subFile.isFile()) {
                continue;
            }
            String name = subFile.getName();
            long lastModified = subFile.lastModified();
            if (lastModified > currentModifyTime) {
                if (".git".equals(name)) {
                    currentRepoType = EasyRepoConstant.REPO_TYPE_GIT;
                    currentModifyTime = lastModified;
                } else if (".svn".equals(name)) {
                    currentRepoType = EasyRepoConstant.REPO_TYPE_SVN;
                    currentModifyTime = lastModified;
                }
            }
        }
        return currentRepoType;
    }
}
