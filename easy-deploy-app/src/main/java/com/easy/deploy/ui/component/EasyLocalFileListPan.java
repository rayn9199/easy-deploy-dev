package com.easy.deploy.ui.component;

import com.easy.deploy.core.deploy.transform.DeployFileTransformer;
import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.core.reader.beans.CommitLogFile;
import com.easy.deploy.core.reader.factory.EasyRepoReaderFactory;
import com.easy.deploy.core.reader.manager.MultiRepoManager;
import com.easy.deploy.core.reader.util.PathUtils;
import com.easy.deploy.ui.component.common.EasyDiffDialog;
import com.easy.deploy.util.SpringContextUtil;
import javafx.stage.Stage;

import java.util.Comparator;
import java.util.List;

public class EasyLocalFileListPan extends EasyFileListPan {
    public void show() {
        setup(Messages.get("localFiles.emptyTitle"), Messages.get("localFiles.emptyHint"));
    }

    @Override
    protected String displayPath(CommitLogFile file) {
        var repo = SpringContextUtil.getBean(MultiRepoManager.class).getCurrentRepo();
        String path = file.getLocalAbsPath() == null ? file.getRepoAbsPath() : file.getLocalAbsPath();
        return repo == null ? path : PathUtils.toProjectRelativePath(path, repo.getRepositoryConfig().getLocalRepoRoot());
    }

    @Override
    protected void compare(CommitLogFile file) {
        new EasyDiffDialog((Stage) getTableView().getScene().getWindow(), file).show();
    }

    public List<CommitLogFile> readFiles() {
        List<CommitLogFile> files = EasyRepoReaderFactory.getLocalRepoFileReader().read();
        files.sort(Comparator.comparingLong(CommitLogFile::getLastModifyTime).reversed());
        DeployFileTransformer.fillDeployInfo(files);
        return files;
    }

    public void displayFiles(List<CommitLogFile> files) {
        replaceFiles(files);
    }
}
