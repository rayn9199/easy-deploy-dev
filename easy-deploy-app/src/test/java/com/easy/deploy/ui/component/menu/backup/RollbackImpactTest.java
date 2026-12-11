package com.easy.deploy.ui.component.menu.backup;

import com.easy.deploy.core.deploy.bean.EasyBackupFile;
import com.easy.deploy.core.deploy.bean.EasyBackupTask;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class RollbackImpactTest {

    private static EasyBackupTask task() {
        EasyBackupTask task = new EasyBackupTask();
        task.setTaskId("7");
        List<EasyBackupFile> files = new ArrayList<>();
        files.add(file("/opt/app/a.class", false));
        files.add(file("/opt/app/b.class", true));
        files.add(file("/opt/app/c.class", true));
        task.setBackupFileList(files);
        return task;
    }

    private static EasyBackupFile file(String path, boolean isNew) {
        EasyBackupFile file = new EasyBackupFile(path, "/backup/" + path);
        file.setNew(isNew);
        return file;
    }

    @Test
    void distinguishesOverwriteAndDeleteNewFile() {
        RollbackImpact impact = RollbackImpact.of(task());
        assertEquals(1, impact.overwriteCount());
        assertEquals(2, impact.deleteNewFileCount());
        assertEquals(3, impact.getItems().size());
    }

    @Test
    void countsOnlySelectedPaths() {
        RollbackImpact impact = RollbackImpact.of(task());
        assertEquals(0, impact.overwriteCountOf(List.of("/opt/app/b.class")));
        assertEquals(1, impact.deleteNewFileCountOf(List.of("/opt/app/b.class")));
        assertEquals(1, impact.overwriteCountOf(List.of("/opt/app/a.class", "/opt/app/c.class")));
        assertEquals(1, impact.deleteNewFileCountOf(List.of("/opt/app/a.class", "/opt/app/c.class")));
    }

    @Test
    void emptyFileListProducesEmptyImpact() {
        EasyBackupTask empty = new EasyBackupTask();
        empty.setBackupFileList(new ArrayList<>());
        RollbackImpact impact = RollbackImpact.of(empty);
        assertEquals(0, impact.getItems().size());
        assertEquals(0, impact.overwriteCount());
        assertEquals(0, impact.deleteNewFileCount());
    }
}
