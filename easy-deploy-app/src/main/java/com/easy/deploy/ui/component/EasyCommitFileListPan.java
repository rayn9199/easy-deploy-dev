package com.easy.deploy.ui.component;

import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.core.reader.beans.CommitLogFile;
import com.easy.deploy.ui.component.common.EasyDiffDialog;
import javafx.stage.Stage;

import java.util.List;

public class EasyCommitFileListPan extends EasyFileListPan {
    private String currentCommitId;

    public void show() {
        setup(Messages.get("commitFiles.emptyTitle"), Messages.get("commitFiles.emptyHint"));
    }

    @Override
    protected String displayPath(CommitLogFile file) {
        return file.getRepoAbsPath();
    }

    @Override
    protected boolean canCompare() { return currentCommitId != null; }

    @Override
    protected void compare(CommitLogFile file) {
        if (canCompare()) {
            new EasyDiffDialog((Stage) getTableView().getScene().getWindow(), file, currentCommitId).show();
        }
    }

    public void refreshData(List<CommitLogFile> files, String commitId) {
        currentCommitId = commitId;
        replaceFiles(files);
    }
}
