package com.easy.deploy.ui.component;

import com.easy.deploy.core.reader.beans.CommitLogFile;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Only checked files belong to the plan. Row focus is reserved for inspection and comparison. */
public final class FileSelection {
    private final Map<String, BooleanProperty> checks = new LinkedHashMap<>();
    private List<CommitLogFile> files = List.of();
    private boolean batching;
    private final Runnable onChange;

    FileSelection(Runnable onChange) {
        this.onChange = onChange;
    }

    void replace(List<CommitLogFile> replacements) {
        files = List.copyOf(replacements);
        checks.clear();
        for (CommitLogFile file : files) {
            BooleanProperty checked = new SimpleBooleanProperty(false);
            checked.addListener((obs, old, value) -> {
                if (!batching) {
                    onChange.run();
                }
            });
            checks.put(file.getLocalAbsPath(), checked);
        }
        onChange.run();
    }

    BooleanProperty checked(CommitLogFile file) {
        return checks.get(file.getLocalAbsPath());
    }

    void setChecked(Collection<CommitLogFile> rows, boolean checked) {
        batching = true;
        try {
            rows.forEach(file -> checked(file).set(checked));
        } finally {
            batching = false;
        }
        onChange.run();
    }

    int size() { return files.size(); }

    List<CommitLogFile> selected() {
        return files.stream().filter(file -> checked(file).get()).toList();
    }

    /** Both sources resolve to the current working copy. Prefer its local change when paths overlap. */
    public static List<CommitLogFile> merge(List<CommitLogFile> committed, List<CommitLogFile> local) {
        Map<String, CommitLogFile> paths = new LinkedHashMap<>();
        committed.forEach(file -> paths.putIfAbsent(file.getLocalAbsPath(), file));
        local.forEach(file -> paths.put(file.getLocalAbsPath(), file));
        return List.copyOf(paths.values());
    }
}
