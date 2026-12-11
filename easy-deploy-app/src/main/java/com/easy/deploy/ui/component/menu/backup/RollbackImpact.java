package com.easy.deploy.ui.component.menu.backup;

import com.easy.deploy.core.deploy.bean.EasyBackupFile;
import com.easy.deploy.core.deploy.bean.EasyBackupTask;

import java.util.ArrayList;
import java.util.List;

/**
 * 回滚影响模型：区分覆盖已有文件（OVERWRITE）与删除部署时新增的文件（DELETE_NEW_FILE）。
 */
public final class RollbackImpact {

    public enum Type {
        /** 用备份还原覆盖远端已有文件 */
        OVERWRITE,
        /** 部署时新增的文件，回滚即删除 */
        DELETE_NEW_FILE
    }

    /** 单个受影响文件 */
    public record Item(String path, Type type) {
    }

    private final EasyBackupTask task;
    private final List<Item> items;

    private RollbackImpact(EasyBackupTask task, List<Item> items) {
        this.task = task;
        this.items = items;
    }

    public static RollbackImpact of(EasyBackupTask task) {
        List<Item> items = new ArrayList<>();
        List<EasyBackupFile> files = task.getBackupFileList();
        if (files != null) {
            for (EasyBackupFile file : files) {
                items.add(new Item(file.getSourcePath(), file.isNew() ? Type.DELETE_NEW_FILE : Type.OVERWRITE));
            }
        }
        return new RollbackImpact(task, items);
    }

    public EasyBackupTask getTask() {
        return task;
    }

    public List<Item> getItems() {
        return items;
    }

    public int overwriteCount() {
        return (int) items.stream().filter(item -> item.type() == Type.OVERWRITE).count();
    }

    public int deleteNewFileCount() {
        return (int) items.stream().filter(item -> item.type() == Type.DELETE_NEW_FILE).count();
    }

    /** 选中路径集合的覆盖/删除统计 */
    public int overwriteCountOf(List<String> selectedPaths) {
        return (int) items.stream()
                .filter(item -> item.type() == Type.OVERWRITE && selectedPaths.contains(item.path()))
                .count();
    }

    public int deleteNewFileCountOf(List<String> selectedPaths) {
        return (int) items.stream()
                .filter(item -> item.type() == Type.DELETE_NEW_FILE && selectedPaths.contains(item.path()))
                .count();
    }
}
