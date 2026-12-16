package com.easy.deploy.ui.component;

import com.easy.deploy.core.reader.beans.CommitLogFile;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class FileSelectionTest {
    @Test
    void checkingOneOrManyFilesNotifiesThePlanOncePerAction() {
        AtomicInteger changes = new AtomicInteger();
        FileSelection selection = new FileSelection(changes::incrementAndGet);
        var files = List.of(file("app.java"), file("app.xml"), file("config.yml"));
        selection.replace(files);
        assertTrue(selection.selected().isEmpty());
        selection.checked(files.getFirst()).set(true);
        assertEquals(List.of(files.getFirst()), selection.selected());
        selection.setChecked(files, true);
        assertEquals(files, selection.selected());
        selection.setChecked(files, false);
        assertTrue(selection.selected().isEmpty());
        assertEquals(4, changes.get());
    }

    @Test
    void replacementCannotSilentlySelectFilesFromAnotherCommit() {
        FileSelection selection = new FileSelection(() -> { });
        var original = file("config.yml");
        selection.replace(List.of(original));
        selection.checked(original).set(true);
        selection.replace(List.of(file("config.yml")));
        assertTrue(selection.selected().isEmpty());
    }

    @Test
    void mergeKeepsSourceOrderAndUsesCurrentWorkingCopyForDuplicates() {
        var first = file("config.yml");
        var second = file("module/config.yml");
        var local = file("config.yml");
        var merged = FileSelection.merge(List.of(first, second, file("config.yml")), List.of(local));
        assertEquals(2, merged.size());
        assertSame(local, merged.getFirst());
        assertSame(second, merged.getLast());
    }

    private CommitLogFile file(String path) {
        CommitLogFile file = new CommitLogFile();
        file.setLocalAbsPath(path);
        return file;
    }
}
