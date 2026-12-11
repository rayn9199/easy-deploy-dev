package com.easy.deploy.ui.event;

import com.easy.deploy.core.reader.beans.config.MultiRepositoryConfig;

import java.util.EventObject;

public class EasyRepoChangedEvent extends EventObject {

    private static final Object NULL_SOURCE = new Object();

    private final MultiRepositoryConfig repo;

    /**
     * 仓库切换事件；repo 为 null 表示当前仓库被删除，主窗口应清空工作区展示。
     */
    public EasyRepoChangedEvent(MultiRepositoryConfig repo) {
        super(repo == null ? NULL_SOURCE : repo);
        this.repo = repo;
    }

    /** 切换后的仓库；null 表示无当前仓库 */
    public MultiRepositoryConfig getRepo() {
        return repo;
    }
}
