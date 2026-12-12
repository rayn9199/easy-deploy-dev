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
import javafx.scene.control.ListView;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.util.Callback;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.SQLException;
import java.util.Collection;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * 标题栏的仓库切换下拉框（含当前仓库路径标签）
 */
class RepoSwitcher {
    private static final Logger log = LoggerFactory.getLogger(RepoSwitcher.class);

    private static final String REPO_SETTING_DIVIDER_LINE = "----------------";

    private static final String CHECKBOX_REPO_SETTING = Messages.get("menu.settings.repo");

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

        // 标题栏切换仓库：扁平样式，品牌色文字
        repoNameComboBox = new ComboBox<>();
        repoNameComboBox.setMinWidth(100);
        repoNameComboBox.setPrefWidth(136);
        repoNameComboBox.setMaxWidth(200);
        repoNameComboBox.setEditable(false); // 设置为可编辑，用户也可以输入自定义仓库名称
        repoNameComboBox.getStyleClass().add("repo-switcher");
        repoNameComboBox.setCellFactory(new Callback<ListView<LocalRepoInfo>, ListCell<LocalRepoInfo>>() {
            @Override
            public ListCell<LocalRepoInfo> call(ListView<LocalRepoInfo> param) {
                return new ListCell<LocalRepoInfo>() {
                    @Override
                    protected void updateItem(LocalRepoInfo localRepo, boolean empty) {
                        super.updateItem(localRepo, empty);
                        String repoName = null;
                        if (localRepo != null) {
                            repoName = localRepo.getRepoName();
                        }
                        if (empty || repoName == null) {
                            setText(null);
                            setGraphic(null);
                        } else {
                            setText(localRepo.getRepoInfo());
                            setId(repoName);
                            setStyle("");  // 恢复默认样式
                            setDisable(false);
                        }
                        if (localRepo != null && localRepo.isEnd()) {  // 如果是分组标题
                            setStyle(getStyle() + ";-fx-border-color: #ddd;-fx-border-width: 0 0 1 0");
                        }
                        setStyle(getStyle() + ";-fx-text-fill: #242426;");
                        if (isSelected()) {
                            setStyle(getStyle() + ";-fx-background-color: transparent");
                            setText("* " + getText());
                        }
                        setOnMouseEntered(event -> {
                            // 鼠标移出后恢复原样
                            if (!isSelected()) {
                                setStyle("-fx-background-color: rgba(208,232,252,0.4);-fx-text-fill: #242426;");
                            } else {
                                setStyle("-fx-background-color: rgb(204,231,254);-fx-border-color:rgb(133,193,245);-fx-text-fill: #242426;");
                            }
                            Object source = event.getSource();
                            log.debug(Messages.log("menu.log.mouseEntered"), source);
                            LocalRepoInfo repo = null;
                            if (source instanceof LocalRepoInfo) {
                                repo = (LocalRepoInfo) source;
                                log.debug(Messages.log("menu.log.repoIsEnd"), repo.isEnd());
                            }
                            if (repo != null && repo.isEnd()) {  // 如果是分组标题
                                setStyle(getStyle() + ";-fx-border-width: 0 0 1 0");
                            }

                        });

                        setOnMouseExited(event -> {
                            if (!isSelected()) {
                                setStyle("-fx-background-color:transparent;-fx-text-fill: #242426;");
                            } else {
                                setStyle("-fx-background-color: rgb(204,231,254);-fx-text-fill: #242426;");
                            }
                            Object source = event.getSource();
                            log.debug(Messages.log("menu.log.mouseExited"), source);
                            LocalRepoInfo repo = null;
                            if (source instanceof LocalRepoInfo) {
                                repo = (LocalRepoInfo) source;
                                log.debug(Messages.log("menu.log.repoIsEnd"), repo.isEnd());
                            }
                            if (repo != null && repo.isEnd()) {  // 如果是分组标题
                                setStyle(getStyle() + ";-fx-border-width: 0 0 1 0");
                            }
                        });


                        //                setOnMouseClicked(event -> {
                        //                    if (isSelected()) {
                        //                        TableView.TableViewSelectionModel<CommitLogFile> selectionModelOnClick = tableView.getSelectionModel();
                        //                        selectionModelOnClick.clearSelection(getIndex());
                        //                    }
                        //                });

                        selectedProperty().addListener((obs, wasSelected, isNowSelected) -> {
                            if (isNowSelected) {
                                setStyle("-fx-background-color: rgb(204,231,254);");
                            } else {
                                setStyle("-fx-background-color:transparent;");
                            }
                        });
                    }
                    @Override
                    protected void layoutChildren() {
                        super.layoutChildren();
                        if (getGraphic() instanceof VBox) {
                            VBox groupContainer = (VBox) getGraphic();
                            for (int i = 0; i < groupContainer.getChildren().size(); i++) {
                                if (groupContainer.getChildren().get(i) instanceof Region) {
                                    Region separator = (Region) groupContainer.getChildren().get(i);
                                    separator.setPrefWidth(getWidth()); // 减去左右内边距
                                }
                            }
                        }
                    }
                };
            }
        });

        repoNameComboBox.setButtonCell(new ListCell<LocalRepoInfo>(){
            @Override
            protected void updateItem(LocalRepoInfo localRepo, boolean empty) {
                super.updateItem(localRepo, empty);
                String localRepoName = null;
                if (localRepo != null) {
                    localRepoName = localRepo.getRepoName();
                }
                if (localRepoName == null) {
                    localRepoName = getId();
                }
                if (localRepoName == null || localRepoName.startsWith("---")) {
                    setText("----------");
                } else if (!CHECKBOX_REPO_SETTING.equals(localRepoName)) {
                    if (localRepo == null) {
                        setText(localRepoName);
                        setId(localRepoName);
                    } else {
                        setText(localRepo.getRepoName());
                        setId(localRepo.getRepoName());
                    }

                }
            }
        });

        repoNameComboBox.getSelectionModel().selectedItemProperty().addListener((obs, oldValue, newValue) -> {
            String newRepoName;
            if (newValue == null) {
                return;
            }
            newRepoName = newValue.getRepoName();
            if (oldValue != null) {
                String oldRepoName = oldValue.getRepoName();
                if (newRepoName == null) {
                    newRepoName = oldRepoName;
                }
            }
            if (CHECKBOX_REPO_SETTING.equals(newRepoName) && oldValue != null) {
                repoSettingsCallback.run();
                repoNameComboBox.getSelectionModel().select(oldValue);
            } else if (oldValue == null || (!CHECKBOX_REPO_SETTING.equals(oldValue.getRepoName()) && !Objects.equals(newValue, oldValue))) {
                Map<String, MultiRepositoryConfig> repoConfigMap = configRegistry.getRepoConfigMap();
                MultiRepositoryConfig multiRepositoryConfig = repoConfigMap.get(newRepoName);
                changeRepo(multiRepositoryConfig);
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
    }

    /**
     * 切换仓库
     */
    void resetRepoList(MultiRepositoryConfig currentRepo) {
        Map<String, MultiRepositoryConfig> repoConfigMap = configRegistry.getRepoConfigMap();
        Collection<MultiRepositoryConfig> multiRepositoryConfigs = repoConfigMap.values();

        LocalRepoInfo[] gitArr = multiRepositoryConfigs.stream().filter(
                config -> EasyRepoConstant.REPO_TYPE_GIT.equals(config.getType())
        ).map(config -> {
            String type = config.getType();
            String path = config.getRepositoryConfig().getLocalRepoRoot();
            return getLocalRepoInfo(type, path);
        }).filter(config -> config.getRepoName() != null).toArray(LocalRepoInfo[]::new);
        LocalRepoInfo[] svnArr = multiRepositoryConfigs.stream().filter(
                config -> EasyRepoConstant.REPO_TYPE_SVN.equals(config.getType())
        ).map(config -> {
            String type = config.getType();
            String path = config.getRepositoryConfig().getLocalRepoRoot();
            return getLocalRepoInfo(type, path);
        }).filter(config -> config.getRepoName() != null).toArray(LocalRepoInfo[]::new);
//        repoNameComboBox.getItems().setAll();
        boolean gitExists = false;
        if (gitArr.length > 0) {
            gitArr[gitArr.length - 1].setEnd(true);
//            repoNameComboBox.getItems().setAll(new LocalRepoInfo("------ Git仓库 ------"));
            repoNameComboBox.getItems().setAll(gitArr); // 添加Git仓库
            gitExists = true;
        }
        if (svnArr.length > 0) {
            svnArr[svnArr.length - 1].setEnd(true);
            if (gitExists) {
                repoNameComboBox.getItems().addAll(svnArr); // 添加Git仓库
            } else {
                repoNameComboBox.getItems().setAll(svnArr); // 添加Git仓库
            }

        }

//        repoNameComboBox.getItems().add(new LocalRepoInfo(REPO_SETTING_DIVIDER_LINE));
        repoNameComboBox.getItems().add(new LocalRepoInfo(CHECKBOX_REPO_SETTING));
        if (currentRepo != null) {
            repoNameComboBox.setValue(new LocalRepoInfo(currentRepo.getRepo()));
            setRepoText(currentRepo.getRepositoryConfig().getLocalRepoRoot());
        }
        updateBranchLabel(currentRepo);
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
            repoNameComboBox.setValue(new LocalRepoInfo(anotherRepo.getRepo()));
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
