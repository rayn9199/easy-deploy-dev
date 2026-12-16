package com.easy.deploy.ui.component.menu;

import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.core.reader.beans.config.MultiRepositoryConfig;
import com.easy.deploy.core.reader.constant.EasyRepoConstant;
import com.easy.deploy.core.reader.factory.EasyRepoReaderFactory;
import com.easy.deploy.core.reader.manager.MultiRepoManager;
import com.easy.deploy.core.reader.manager.idea.EasyIdeaProjectConfigManager;
import com.easy.deploy.core.reader.registry.ConfigRegistry;
import com.easy.deploy.core.repo.ILocalRepositoryReader;
import com.easy.deploy.core.repo.bean.LocalRepoInfo;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;

import java.sql.SQLException;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * 标题栏的仓库切换下拉框（含当前仓库路径标签）
 */
class RepoSwitcher {
    private final LocalRepoInfo settings = new LocalRepoInfo(Messages.get("menu.settings.repo"));
    private boolean updating;

    private final ConfigRegistry configRegistry;
    private final MultiRepoManager multiRepoManager;
    private final Consumer<MultiRepositoryConfig> repoChangedCallback;
    private final Runnable repoSettingsCallback;

    private final Label repoLabel;

    private final Label branchLabel;

    private final ComboBox<LocalRepoInfo> repoNameComboBox;

    RepoSwitcher(ConfigRegistry configRegistry, MultiRepoManager multiRepoManager,
                 Consumer<MultiRepositoryConfig> repoChangedCallback, Runnable repoSettingsCallback) {
        this.configRegistry = configRegistry;
        this.multiRepoManager = multiRepoManager;
        this.repoChangedCallback = repoChangedCallback;
        this.repoSettingsCallback = repoSettingsCallback;

        repoLabel = new Label();
        repoLabel.getStyleClass().add("repo-path");

        branchLabel = new Label();
        branchLabel.getStyleClass().add("repo-branch");
        branchLabel.visibleProperty().bind(branchLabel.textProperty().isNotEmpty());
        branchLabel.managedProperty().bind(branchLabel.visibleProperty());

        repoNameComboBox = new ComboBox<>();
        repoNameComboBox.setPrefWidth(204);
        repoNameComboBox.getStyleClass().add("repo-switcher");
        repoNameComboBox.setPromptText(Messages.get("menu.settings.repo"));
        repoNameComboBox.setCellFactory(list -> new ListCell<>() {
            @Override
            protected void updateItem(LocalRepoInfo repo, boolean empty) {
                super.updateItem(repo, empty);
                setText(empty || repo == null ? null : repo.getRepoInfo());
                setGraphic(!empty && repo == settings ? com.easy.deploy.ui.component.common.EasyIcons.sliders() : null);
            }
        });
        repoNameComboBox.setButtonCell(new ListCell<>() {
            @Override
            protected void updateItem(LocalRepoInfo repo, boolean empty) {
                super.updateItem(repo, empty);
                setText(empty || repo == null ? Messages.get("menu.settings.repo") : repo.getRepoName());
            }
        });
        repoNameComboBox.setOnAction(event -> {
            LocalRepoInfo selected = repoNameComboBox.getValue();
            if (updating || selected == null) return;
            if (selected == settings) {
                resetRepoList(multiRepoManager.getCurrentRepo());
                javafx.application.Platform.runLater(repoSettingsCallback);
            } else {
                MultiRepositoryConfig repo = configRegistry.getRepoConfigMap().get(selected.getRepoName());
                if (repo != null && !Objects.equals(repo, multiRepoManager.getCurrentRepo())) {
                    changeRepo(repo);
                }
            }
        });
    }

    ComboBox<LocalRepoInfo> getComboBox() {
        return repoNameComboBox;
    }

    Label getRepoLabel() {
        return repoLabel;
    }

    Label getBranchLabel() {
        return branchLabel;
    }

    public void setRepoText(String text) {
        // 添加窗口标题
        repoLabel.setText(text);
        repoNameComboBox.setTooltip(text.isBlank() ? null : new javafx.scene.control.Tooltip(text));
    }

    /**
     * 切换仓库
     */
    void resetRepoList(MultiRepositoryConfig currentRepo) {
        updating = true;
        try {
            var choices = configRegistry.getRepoConfigMap().values().stream()
                    .sorted(java.util.Comparator.comparing(MultiRepositoryConfig::getType)
                            .thenComparing(MultiRepositoryConfig::getRepo))
                    .map(repo -> new LocalRepoInfo(repo.getRepo(),
                            getLocalRepoInfo(repo.getType(), repo.getRepositoryConfig().getLocalRepoRoot()).getBranchName()))
                    .toList();
            repoNameComboBox.getItems().setAll(choices);
            repoNameComboBox.getItems().add(settings);
            repoNameComboBox.setValue(currentRepo == null ? null : new LocalRepoInfo(currentRepo.getRepo()));
            setRepoText(currentRepo == null ? "" : currentRepo.getRepositoryConfig().getLocalRepoRoot());
            updateBranchLabel(currentRepo);
        } finally {
            updating = false;
        }
    }

    /**
     * 标题栏分支信息标签：Git · main / SVN 等
     */
    private void updateBranchLabel(MultiRepositoryConfig repo) {
        if (repo == null) {
            branchLabel.setText("");
            return;
        }
        String typeText = EasyRepoConstant.REPO_TYPE_SVN.equals(repo.getType()) ? "SVN" : "Git";
        String branch = "";
        try {
            LocalRepoInfo info = getLocalRepoInfo(repo.getType(), repo.getRepositoryConfig().getLocalRepoRoot());
            branch = info.getBranchName();
        } catch (Exception ignored) {
        }
        branchLabel.setText(branch != null && !branch.isBlank()
                ? typeText + " · " + branch : typeText);
    }

    private LocalRepoInfo getLocalRepoInfo(String type, String path) {
        ILocalRepositoryReader localRepositoryInfoReader = EasyRepoReaderFactory.getLocalRepositoryInfoReader(type);
        return localRepositoryInfoReader.read(path);
    }

    private void changeRepo(MultiRepositoryConfig anotherRepo) {
        if (anotherRepo != null) {
            setRepoText(anotherRepo.getRepositoryConfig().getLocalRepoRoot());
            try {
                multiRepoManager.switchTo(anotherRepo);

                // 刷新 IDEA 项目配置
                EasyIdeaProjectConfigManager easyIdeaProjectConfigManager = com.easy.deploy.util.SpringContextUtil.getBean(EasyIdeaProjectConfigManager.class);
                if (easyIdeaProjectConfigManager != null) {
                    easyIdeaProjectConfigManager.refresh();
                }
            } catch (SQLException e) {
                throw new RuntimeException(Messages.get("menu.repoSwitchFailed"));
            }
            repoChangedCallback.accept(anotherRepo);
            updateBranchLabel(anotherRepo);
        }

    }
}
