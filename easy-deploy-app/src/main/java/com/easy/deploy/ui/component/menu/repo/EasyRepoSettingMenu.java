package com.easy.deploy.ui.component.menu.repo;

import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.core.reader.beans.config.MultiRepositoryConfig;
import com.easy.deploy.core.reader.beans.config.RepositoryConfig;
import com.easy.deploy.core.reader.constant.EasyRepoConstant;
import com.easy.deploy.core.reader.factory.EasyRepoReaderFactory;
import com.easy.deploy.core.reader.manager.MultiRepoManager;
import com.easy.deploy.core.reader.manager.db.DBManager;
import com.easy.deploy.core.reader.manager.db.RepoCredentialDAO;
import com.easy.deploy.core.reader.manager.idea.EasyIdeaProjectConfigManager;
import com.easy.deploy.core.reader.registry.ConfigRegistry;
import com.easy.deploy.core.repo.bean.LocalRepoInfo;
import com.easy.deploy.ui.event.EasyRepoChangedEvent;
import com.easy.deploy.ui.event.EasyRepoChangedListener;
import com.easy.deploy.ui.theme.EasyTheme;
import com.easy.deploy.ui.component.common.EasyIcons;
import com.easy.deploy.ui.component.common.WindowChrome;
import com.easy.deploy.ui.component.common.EasyTableStyles;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public class EasyRepoSettingMenu {
    private static final Logger log = LoggerFactory.getLogger(EasyRepoSettingMenu.class);
    private final Stage ownerStage;

    private final List<EasyRepoChangedListener> listeners = new ArrayList<>();
    private final RepoCredentialDAO repoCredentialDAO;
    private final ConfigRegistry configRegistry;
    private final MultiRepoManager multiRepoManager;
    private final EasyIdeaProjectConfigManager easyIdeaProjectConfigManager;

    private Stage settingsStage;
    private boolean welcoming;
    private TableView<MultiRepositoryConfig> tableView;
    private ObservableList<MultiRepositoryConfig> repoList;
    private ListView<String> categoryListView;
    private TextField searchField;
    private VBox detailsPane;
    private Label headerCountLabel;
    private Label statusLabel;
    private VBox workspaceBox;
    private RepoEditDialog repoEditDialog;
    private RepoImportExport repoImportExport;

    /** 分类过滤：全部 / Git / SVN */
    private static final String CATEGORY_ALL = "all";
    private String selectedCategory = CATEGORY_ALL;

    public EasyRepoSettingMenu(Stage ownerStage, RepoCredentialDAO repoCredentialDAO, ConfigRegistry configRegistry, MultiRepoManager multiRepoManager, EasyIdeaProjectConfigManager easyIdeaProjectConfigManager) {
        this.ownerStage = ownerStage;
        this.repoCredentialDAO = repoCredentialDAO;
        this.configRegistry = configRegistry;
        this.multiRepoManager = multiRepoManager;
        this.easyIdeaProjectConfigManager = easyIdeaProjectConfigManager;
    }

    public EasyRepoSettingMenu(Stage ownerStage) {
        this.ownerStage = ownerStage;
        RepoCredentialDAO tempDao = null;
        ConfigRegistry tempConfigRegistry = null;
        MultiRepoManager tempMultiRepoManager = null;
        EasyIdeaProjectConfigManager tempEasyIdeaProjectConfigManager = null;
        // 通过Spring Context Util获取实例
        try {
            tempDao = com.easy.deploy.util.SpringContextUtil.getBean(RepoCredentialDAO.class);
            tempConfigRegistry = com.easy.deploy.util.SpringContextUtil.getBean(ConfigRegistry.class);
            tempMultiRepoManager = com.easy.deploy.util.SpringContextUtil.getBean(MultiRepoManager.class);
            tempEasyIdeaProjectConfigManager = com.easy.deploy.util.SpringContextUtil.getBean(EasyIdeaProjectConfigManager.class);
        } catch (Exception e) {
            // 如果无法获取实例，记录错误但不创建实例，稍后处理
            org.slf4j.LoggerFactory.getLogger(EasyRepoSettingMenu.class)
                .error(Messages.log("repo.log.beanUnavailable"), e);
        }
        this.repoCredentialDAO = tempDao;
        this.configRegistry = tempConfigRegistry;
        this.multiRepoManager = tempMultiRepoManager;
        this.easyIdeaProjectConfigManager = tempEasyIdeaProjectConfigManager;
    }

    public void popupSettingMenu() {
        settingsStage = new Stage();
        settingsStage.setTitle(Messages.get("repo.manager.title"));
        settingsStage.initModality(Modality.WINDOW_MODAL);
        settingsStage.initOwner(ownerStage);
        settingsStage.initStyle(StageStyle.UNDECORATED);
        welcoming = configRegistry.getRepoConfigMap().isEmpty();

        this.repoEditDialog = new RepoEditDialog(repoCredentialDAO, configRegistry, multiRepoManager,
                easyIdeaProjectConfigManager, this::onRepoSaved, this::useForWorkspace);
        this.repoImportExport = new RepoImportExport(settingsStage, configRegistry, multiRepoManager,
                easyIdeaProjectConfigManager, this::onRepoSaved);

        if (welcoming) {
            showWelcome();
            return;
        }
        settingsStage.setMinWidth(900);
        settingsStage.setMinHeight(560);
        // 头部：标题 + 计数 + 关闭按钮
        Label titleLabel = new Label(Messages.get("repo.manager.title"));
        titleLabel.getStyleClass().add("section-header");
        headerCountLabel = new Label();
        headerCountLabel.getStyleClass().add("section-count");
        Button headerCloseButton = new Button();
        headerCloseButton.setGraphic(com.easy.deploy.ui.component.common.EasyIcons.close());
        headerCloseButton.getStyleClass().add("window-button");
        headerCloseButton.setAccessibleText(Messages.get("common.close"));
        headerCloseButton.setTooltip(new Tooltip(Messages.get("common.close")));
        headerCloseButton.setOnAction(event -> settingsStage.close());
        Region headerSpacer = new Region();
        HBox.setHgrow(headerSpacer, Priority.ALWAYS);
        HBox header = new HBox(10, titleLabel, headerCountLabel, headerSpacer, headerCloseButton);
        header.setAlignment(Pos.CENTER_LEFT);
        header.getStyleClass().add("dialog-header");

        javafx.scene.layout.BorderPane root = new javafx.scene.layout.BorderPane();
        root.getStyleClass().add("dialog-root");
        com.easy.deploy.ui.component.common.WindowChrome.enableDrag(settingsStage, header);
        root.setTop(header);
        root.setLeft(createCategoryPane());
        root.setCenter(createRepoListPane());
        root.setRight(createDetailsPane());
        root.setBottom(createBottomPane());
        javafx.scene.layout.BorderPane.setMargin(root.getLeft(), new Insets(12, 6, 12, 16));
        javafx.scene.layout.BorderPane.setMargin(root.getCenter(), new Insets(12, 6, 12, 6));
        javafx.scene.layout.BorderPane.setMargin(root.getRight(), new Insets(12, 16, 12, 6));

        refreshRepoData();

        Scene scene = EasyTheme.apply(new Scene(
                com.easy.deploy.ui.component.common.WindowChrome.createShadowShell(root),
                Math.min(1144, ownerStage.getWidth()), Math.min(704, ownerStage.getHeight())));
        scene.setFill(javafx.scene.paint.Color.TRANSPARENT);
        settingsStage.setScene(scene);
        settingsStage.show();
    }

    /**
     * 左侧：仓库分类（全部/Git/SVN）+ 当前工作区
     */
    private VBox createCategoryPane() {
        Label title = new Label(Messages.get("repo.category.title"));
        title.getStyleClass().add("section-header");
        HBox titleRow = new HBox(title);
        titleRow.setPadding(new Insets(4, 16, 8, 16));
        Button addButton = new Button(Messages.get("repo.button.add"));
        addButton.getStyleClass().add(EasyTheme.BTN_PRIMARY);
        addButton.setMaxWidth(Double.MAX_VALUE);
        addButton.setOnAction(event -> repoEditDialog.show(null, settingsStage));
        VBox.setMargin(addButton, new Insets(0, 16, 12, 16));

        categoryListView = new ListView<>();
        categoryListView.getStyleClass().add("environment-list");
        categoryListView.setCellFactory(list -> new ListCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setGraphic(null);
                    return;
                }
                String[] parts = item.split(" · ");
                Label name = new Label(parts[0]);
                Region spacer = new Region();
                HBox.setHgrow(spacer, Priority.ALWAYS);
                Label count = new Label(parts.length > 1 ? parts[parts.length - 1] : "");
                count.getStyleClass().add("section-count");
                HBox content = new HBox(8, name, spacer, count);
                content.setAlignment(Pos.CENTER_LEFT);
                setText(null);
                setGraphic(content);
            }
        });
        categoryListView.getSelectionModel().selectedItemProperty().addListener((obs, oldValue, newValue) -> {
            if (newValue != null) {
                selectedCategory = categoryKeyOf(newValue);
                renderRepoTable();
            }
        });
        categoryListView.setPrefHeight(144);
        categoryListView.setMinHeight(144);
        categoryListView.setMaxHeight(144);
        updateCategoryItems();

        Label workspaceTitle = new Label(Messages.get("repo.currentWorkspace"));
        workspaceTitle.getStyleClass().add("field-hint");
        workspaceTitle.setPadding(new Insets(12, 16, 0, 16));
        workspaceTitle.setStyle("-fx-border-color: -ed-border transparent transparent transparent; -fx-border-width: 1px;");
        workspaceBox = new VBox(8);
        workspaceBox.setPadding(new Insets(4, 16, 0, 16));
        updateWorkspaceBox();
        Region spacer = new Region();
        VBox.setVgrow(spacer, Priority.ALWAYS);
        Label browseNote = new Label(Messages.get("repo.browseNote"));
        browseNote.getStyleClass().add("field-hint");
        browseNote.setWrapText(true);
        VBox.setMargin(browseNote, new Insets(0, 16, 12, 16));

        VBox pane = new VBox(8, titleRow, addButton, categoryListView, workspaceTitle,
                workspaceBox, spacer, browseNote);
        pane.getStyleClass().add("card");
        pane.setPrefWidth(192);
        pane.setMinWidth(192);
        pane.setMaxWidth(192);
        return pane;
    }

    private String categoryKeyOf(String display) {
        if (display.startsWith("Git")) {
            return EasyRepoConstant.REPO_TYPE_GIT;
        }
        if (display.startsWith("SVN")) {
            return EasyRepoConstant.REPO_TYPE_SVN;
        }
        return CATEGORY_ALL;
    }

    private void updateCategoryItems() {
        Map<String, MultiRepositoryConfig> repoConfigMap = configRegistry.getRepoConfigMap();
        long gitCount = repoConfigMap.values().stream()
                .filter(config -> EasyRepoConstant.REPO_TYPE_GIT.equals(config.getType())).count();
        long svnCount = repoConfigMap.values().stream()
                .filter(config -> EasyRepoConstant.REPO_TYPE_SVN.equals(config.getType())).count();
        ObservableList<String> items = FXCollections.observableArrayList(
                Messages.get("repo.category.all", repoConfigMap.size()),
                "Git · " + gitCount,
                "SVN · " + svnCount);
        categoryListView.setItems(items);
        int selectIndex = EasyRepoConstant.REPO_TYPE_GIT.equals(selectedCategory) ? 1
                : EasyRepoConstant.REPO_TYPE_SVN.equals(selectedCategory) ? 2 : 0;
        categoryListView.getSelectionModel().select(selectIndex);
    }

    /**
     * 当前工作区卡片：仓库名 + 类型·分支 + 本地路径
     */
    private void updateWorkspaceBox() {
        workspaceBox.getChildren().clear();
        MultiRepositoryConfig currentRepo = multiRepoManager.getCurrentRepo();
        if (currentRepo == null) {
            Label empty = new Label(Messages.get("repo.workspaceEmpty"));
            empty.getStyleClass().add("field-hint");
            workspaceBox.getChildren().add(empty);
            return;
        }
        Label name = new Label(currentRepo.getRepo());
        name.getStyleClass().add("repo-workspace-name");
        String branch = branchOf(currentRepo);
        Label typeLabel = new Label(typeText(currentRepo) + (branch.isBlank() ? "" : " · " + branch));
        typeLabel.getStyleClass().addAll("tag", "branch");
        String path = currentRepo.getRepositoryConfig() != null
                ? currentRepo.getRepositoryConfig().getLocalRepoRoot() : "";
        Label pathLabel = new Label(path);
        pathLabel.getStyleClass().addAll("repo-path");
        pathLabel.setWrapText(true);
        workspaceBox.getChildren().addAll(name, typeLabel, pathLabel);
    }

    /**
     * 中间：仓库列表（搜索 + 表格）
     */
    private VBox createRepoListPane() {
        Label title = new Label(Messages.get("repo.list.title"));
        title.getStyleClass().add("section-header");
        Button refreshButton = new Button(Messages.get("common.refresh"));
        refreshButton.getStyleClass().add(EasyTheme.BTN_SECONDARY);
        refreshButton.getStyleClass().add(EasyTheme.BTN_COMPACT);
        refreshButton.setOnAction(event -> refreshRepoData());
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox header = new HBox(10, title, spacer, refreshButton);
        header.setAlignment(Pos.CENTER_LEFT);
        header.getStyleClass().add("card-header-with-field");

        searchField = new TextField();
        searchField.setPromptText(Messages.get("repo.search.prompt"));
        searchField.textProperty().addListener((obs, oldValue, newValue) -> renderRepoTable());
        VBox.setMargin(searchField, new Insets(0, 16, 12, 16));

        tableView = new TableView<>();
        tableView.getStyleClass().add("host-table");
        TableColumn<MultiRepositoryConfig, String> nameCol = new TableColumn<>(Messages.get("repo.column.name"));
        nameCol.setMinWidth(118);
        nameCol.setCellValueFactory(cellData -> new javafx.beans.property.SimpleStringProperty(cellData.getValue().getRepo()));
        TableColumn<MultiRepositoryConfig, String> typeCol = new TableColumn<>(Messages.get("repo.column.type"));
        typeCol.setMinWidth(70);
        typeCol.setCellValueFactory(cellData -> new javafx.beans.property.SimpleStringProperty(typeText(cellData.getValue())));
        typeCol.setPrefWidth(80);
        TableColumn<MultiRepositoryConfig, String> dirCol = new TableColumn<>(Messages.get("repo.column.localDir"));
        dirCol.setMinWidth(162);
        dirCol.setCellValueFactory(cellData -> {
            RepositoryConfig repoConfig = cellData.getValue().getRepositoryConfig();
            return new javafx.beans.property.SimpleStringProperty(repoConfig != null ? repoConfig.getLocalRepoRoot() : "");
        });
        dirCol.setCellFactory(EasyTableStyles.createEllipsisCellFactory(true));
        tableView.getColumns().addAll(nameCol, typeCol, dirCol);
        EasyTableStyles.fitScrollableColumns(tableView);
        tableView.getSelectionModel().selectedItemProperty().addListener((obs, oldValue, newValue) -> updateDetails(newValue));
        tableView.setRowFactory(tv -> {
            TableRow<MultiRepositoryConfig> row = new TableRow<>();
            row.setOnMouseClicked(event -> {
                if (event.getClickCount() == 2 && !row.isEmpty()) {
                    repoEditDialog.show(row.getItem(), settingsStage);
                }
            });
            return row;
        });
        tableView.setPlaceholder(new Label(Messages.get("repo.list.empty")));
        tableView.setPrefHeight(304);
        tableView.setMinHeight(160);
        VBox.setVgrow(tableView, Priority.NEVER);
        repoListFooter = new Label();
        repoListFooter.getStyleClass().add("field-hint");
        HBox footer = new HBox(repoListFooter);
        footer.setAlignment(Pos.CENTER_LEFT);
        footer.getStyleClass().add("card-footer");
        Label pathNote = new Label(Messages.get("repo.list.pathNote"));
        pathNote.getStyleClass().add("field-hint");
        Region listSpacer = new Region();
        VBox.setVgrow(listSpacer, Priority.ALWAYS);
        VBox.setMargin(pathNote, new Insets(0, 16, 12, 16));
        VBox pane = new VBox(header, searchField, tableView, footer, listSpacer, pathNote);
        pane.getStyleClass().add("card");
        return pane;
    }

    private Label repoListFooter;

    private ScrollPane createDetailsPane() {
        detailsPane = new VBox(10);
        detailsPane.setPadding(new Insets(16));
        ScrollPane scrollPane = new ScrollPane(detailsPane);
        scrollPane.getStyleClass().addAll("card", "details-scroll");
        scrollPane.setFitToWidth(true);
        scrollPane.setPrefWidth(364);
        scrollPane.setMinWidth(320);
        scrollPane.setMaxWidth(364);
        detailsPane.minHeightProperty().bind(scrollPane.heightProperty().subtract(2));
        updateDetails(null);
        return scrollPane;
    }

    private void updateDetails(MultiRepositoryConfig repo) {
        detailsPane.getChildren().clear();
        if (repo == null) {
            Label title = new Label(Messages.get("repo.details.title"));
            title.getStyleClass().add("section-header");
            Label hint = new Label(Messages.get("repo.details.empty"));
            hint.setWrapText(true);
            hint.getStyleClass().add("field-hint");
            detailsPane.getChildren().addAll(title, hint);
            return;
        }
        Label title = new Label(repo.getRepo());
        title.getStyleClass().add("section-header");
        title.setWrapText(true);
        Label typeTag = new Label(typeText(repo));
        typeTag.getStyleClass().addAll("tag", "info");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox titleRow = new HBox(8, title, spacer, typeTag);
        titleRow.setAlignment(Pos.CENTER_LEFT);
        boolean isCurrent = multiRepoManager.getCurrentRepo() != null
                && multiRepoManager.getCurrentRepo().getRepo().equals(repo.getRepo());
        Label status = new Label(Messages.get(isCurrent
                ? "repo.details.usedCurrent" : "repo.details.configured"));
        status.getStyleClass().add("field-hint");
        detailsPane.getChildren().addAll(titleRow, status);

        // 操作按钮：编辑（主） / 用于工作区（次）
        Button editButton = new Button(Messages.get("repo.button.edit"));
        editButton.getStyleClass().add(EasyTheme.BTN_PRIMARY);
        editButton.setOnAction(event -> repoEditDialog.show(repo, settingsStage));
        Button useButton = new Button(Messages.get("repo.detail.useForWorkspace"));
        useButton.getStyleClass().add(EasyTheme.BTN_SECONDARY);
        useButton.setDisable(isCurrent);
        useButton.setOnAction(event -> useForWorkspace(repo));
        HBox actions = new HBox(8, editButton, useButton);
        Separator actionSeparator = new Separator();
        VBox.setMargin(actionSeparator, new Insets(6, 0, 6, 0));
        detailsPane.getChildren().addAll(actions, actionSeparator);

        // 本地仓库信息
        Label sectionTitle = new Label(Messages.get("repo.detail.localRepo"));
        sectionTitle.getStyleClass().add("form-section");
        GridPane grid = new GridPane();
        grid.setHgap(8);
        grid.setVgap(8);
        int row = 0;
        String localRoot = repo.getRepositoryConfig() != null ? repo.getRepositoryConfig().getLocalRepoRoot() : "";
        row = addDetail(grid, row, Messages.get("repo.detail.localDir"), localRoot);
        String branch = branchOf(repo);
        if (!branch.isBlank()) {
            row = addDetail(grid, row, Messages.get("repo.detail.branch"), branch);
        }
        String authText = EasyRepoConstant.REPO_TYPE_GIT.equals(repo.getType())
                ? Messages.get("repo.detail.authGit")
                : Messages.get("repo.detail.authSvn");
        addDetail(grid, row, Messages.get("repo.detail.auth"), authText);
        detailsPane.getChildren().addAll(sectionTitle, grid);

        Separator localInfoSeparator = new Separator();
        VBox.setMargin(localInfoSeparator, new Insets(6, 0, 6, 0));
        detailsPane.getChildren().add(localInfoSeparator);

        // 显式切换工作区说明
        Label switchTitle = new Label(Messages.get("repo.detail.explicitSwitchTitle"));
        switchTitle.getStyleClass().add("empty-state-title");
        Label switchNote = new Label(Messages.get("repo.detail.explicitSwitchNote"));
        switchNote.setWrapText(true);
        switchNote.getStyleClass().add("field-hint");
        VBox switchBox = new VBox(4, switchTitle, switchNote);
        switchBox.getStyleClass().addAll("status-box", "info");
        switchBox.setMaxWidth(Double.MAX_VALUE);
        detailsPane.getChildren().add(switchBox);
        Region detailSpacer = new Region();
        VBox.setVgrow(detailSpacer, Priority.ALWAYS);
        detailsPane.getChildren().add(detailSpacer);

        // 删除仓库（危险文字按钮） + 不删除本地代码说明
        Button deleteButton = new Button(Messages.get("repo.button.delete"));
        deleteButton.getStyleClass().add("danger-link");
        deleteButton.setGraphic(com.easy.deploy.ui.component.common.EasyIcons.trash());

        deleteButton.setOnAction(event -> deleteRepo(repo));
        Label safeNote = new Label(Messages.get("repo.delete.safeNote"));
        safeNote.getStyleClass().add("field-hint");
        Region deleteSpacer = new Region();
        HBox.setHgrow(deleteSpacer, Priority.ALWAYS);
        HBox deleteRow = new HBox(8, deleteButton, deleteSpacer, safeNote);
        deleteRow.setAlignment(Pos.CENTER_LEFT);
        detailsPane.getChildren().add(deleteRow);
    }

    private int addDetail(GridPane grid, int row, String labelText, String value) {
        Label label = new Label(labelText);
        label.getStyleClass().add("field-hint");
        Label valueLabel = new Label(value == null || value.isBlank() ? "—" : value);
        valueLabel.setWrapText(true);
        grid.add(label, 0, row);
        grid.add(valueLabel, 1, row);
        return row + 1;
    }

    /**
     * 底部：导入/导出（次） + 状态说明 + 关闭
     */
    private HBox createBottomPane() {
        Button importButton = new Button(Messages.get("common.import"));
        importButton.getStyleClass().add(EasyTheme.BTN_SECONDARY);
        importButton.setOnAction(event -> repoImportExport.importRepos());
        Button exportButton = new Button(Messages.get("common.export"));
        exportButton.getStyleClass().add(EasyTheme.BTN_SECONDARY);
        exportButton.setOnAction(event -> repoImportExport.exportRepos());
        statusLabel = new Label(Messages.get("repo.importNote"));
        statusLabel.getStyleClass().add("field-hint");
        statusLabel.setWrapText(true);
        Region bottomSpacer = new Region();
        HBox.setHgrow(bottomSpacer, Priority.ALWAYS);
        Button closeButton = new Button(Messages.get("common.close"));
        closeButton.setCancelButton(true);
        closeButton.setOnAction(event -> settingsStage.close());
        HBox bottom = new HBox(10, importButton, exportButton, statusLabel, bottomSpacer, closeButton);
        bottom.setAlignment(Pos.CENTER_LEFT);
        bottom.getStyleClass().add("dialog-footer");
        return bottom;
    }

    /** The first repository needs no category browser or empty details sidebar. */
    private void showWelcome() {
        Button close = new Button("", EasyIcons.close());
        close.getStyleClass().add("window-button");
        close.setCancelButton(true);
        close.setAccessibleText(Messages.get("common.close"));
        close.setOnAction(event -> settingsStage.close());
        Label mark = new Label("", EasyIcons.layers());
        mark.getStyleClass().add("app-logo");
        Label brand = new Label("EasyDeploy");
        brand.getStyleClass().add("app-title");
        Region space = new Region();
        HBox.setHgrow(space, Priority.ALWAYS);
        HBox header = new HBox(8, mark, brand, space, close);
        header.setAlignment(Pos.CENTER_LEFT);
        header.getStyleClass().addAll("title-bar", "welcome-header");

        Label heading = new Label(Messages.get("repo.welcome.title"));
        heading.getStyleClass().add("welcome-title");
        Label hint = new Label(Messages.get("repo.welcome.hint"));
        hint.getStyleClass().add("welcome-description");
        hint.setWrapText(true);
        Button add = welcomeAction("repo.welcome.local", "repo.welcome.localHint", EasyIcons.branch());
        add.setOnAction(event -> repoEditDialog.show(null, settingsStage));
        Button load = welcomeAction("common.import", "repo.welcome.importHint", EasyIcons.packageBox());
        load.setOnAction(event -> repoImportExport.importRepos());
        VBox content = new VBox(10, heading, hint, add, load);
        VBox.setMargin(hint, new Insets(0, 0, 10, 0));
        content.setPadding(new Insets(24, 30, 28, 30));
        VBox root = new VBox(header, content);
        root.getStyleClass().add("dialog-root");
        WindowChrome.install(settingsStage, root, header, 568, 362);
        settingsStage.show();
    }

    private static Button welcomeAction(String title, String hint, javafx.scene.shape.SVGPath icon) {
        Label badge = new Label("", icon);
        badge.getStyleClass().add("welcome-icon");
        Label name = new Label(Messages.get(title));
        name.getStyleClass().add("section-header");
        Label description = new Label(Messages.get(hint));
        description.getStyleClass().add("field-hint");
        VBox text = new VBox(4, name, description);
        text.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(text, Priority.ALWAYS);
        HBox row = new HBox(14, badge, text, EasyIcons.arrowRight());
        row.setAlignment(Pos.CENTER_LEFT);
        row.setMouseTransparent(true);
        Button button = new Button("", row);
        button.getStyleClass().add("welcome-action");
        button.setAccessibleText(name.getText() + " " + description.getText());
        button.setMaxWidth(Double.MAX_VALUE);
        row.prefWidthProperty().bind(button.widthProperty().subtract(36));
        return button;
    }

    private void useForWorkspace(MultiRepositoryConfig repo) {
        try {
            multiRepoManager.switchTo(repo);
            if (easyIdeaProjectConfigManager != null) {
                easyIdeaProjectConfigManager.refresh();
            }
            fireEasyRepoChangedEvent(repo);
            if (welcoming) {
                settingsStage.close();
                return;
            }
            updateWorkspaceBox();
            updateDetails(repo);
            updateHeaderCount();
            com.easy.deploy.ui.component.common.EasyToast.success(settingsStage,
                    Messages.get("repo.switch.success", repo.getRepo()));
        } catch (Exception e) {
            log.error(Messages.log("repo.log.switchFailed"), e.getMessage(), e);
            showAlert(Alert.AlertType.ERROR, Messages.get("common.error"),
                    Messages.get("repo.switch.failed", e.getMessage()));
        }
    }

    /**
     * 删除仓库：危险确认；删除当前仓库时清理并通知主窗口
     */
    private void deleteRepo(MultiRepositoryConfig repo) {
        boolean confirmed = com.easy.deploy.ui.component.common.EasyConfirmDialog.confirmDanger(
                settingsStage, Messages.get("repo.delete.confirmTitle"),
                Messages.get("repo.delete.confirmText", repo.getRepo()),
                Messages.get("repo.delete.safeNote"), Messages.get("repo.button.delete"));
        if (!confirmed) {
            return;
        }
        try {
            DBManager dbManager = com.easy.deploy.util.SpringContextUtil.getBean(DBManager.class);
            dbManager.updateWithParams("DELETE FROM easy_repo WHERE repo = ?", repo.getRepo());
            configRegistry.getRepoConfigMap().remove(repo.getRepo());
            boolean wasCurrent = multiRepoManager.clearCurrentIfCurrent(repo.getRepo());
            refreshRepoData();
            updateDetails(null);
            if (wasCurrent) {
                updateWorkspaceBox();
                fireEasyRepoChangedEvent(null);
            }
            com.easy.deploy.ui.component.common.EasyToast.success(settingsStage,
                    Messages.get("repo.delete.success"));
        } catch (Exception e) {
            log.error(Messages.log("repo.log.deleteFailed"), e.getMessage(), e);
            showAlert(Alert.AlertType.ERROR, Messages.get("common.error"),
                    Messages.get("repo.delete.failed", e.getMessage()));
        }
    }

    /** 保存/导入后的统一刷新：表格、分类计数、头部计数与状态 */
    private void onRepoSaved() {
        if (welcoming) {
            // The editor may explicitly switch workspaces after the save callback returns.
            Stage welcome = settingsStage;
            javafx.application.Platform.runLater(() -> {
                if (welcome.isShowing() && !configRegistry.getRepoConfigMap().isEmpty()) {
                    welcome.close();
                    popupSettingMenu();
                }
            });
            return;
        }
        refreshRepoData();
        statusLabel.setText(Messages.get("repo.detail.savedAt",
                java.time.LocalTime.now().withNano(0)
                        .format(java.time.format.DateTimeFormatter.ISO_LOCAL_TIME)));
    }

    private void refreshRepoData() {
        configRegistry.refresh();
        updateCategoryItems();
        renderRepoTable();
        updateWorkspaceBox();
        updateHeaderCount();
    }

    private void renderRepoTable() {
        if (tableView == null) {
            return;
        }
        String query = searchField == null || searchField.getText() == null
                ? "" : searchField.getText().trim().toLowerCase();
        Map<String, MultiRepositoryConfig> repoConfigMap = configRegistry.getRepoConfigMap();
        repoList = FXCollections.observableArrayList(repoConfigMap.values().stream()
                .filter(config -> CATEGORY_ALL.equals(selectedCategory) || selectedCategory.equals(config.getType()))
                .filter(config -> query.isEmpty() || config.getRepo().toLowerCase().contains(query)
                        || (config.getRepositoryConfig() != null && config.getRepositoryConfig()
                                .getLocalRepoRoot() != null
                                && config.getRepositoryConfig().getLocalRepoRoot().toLowerCase().contains(query)))
                .toList());
        tableView.setItems(repoList);
        if (!repoList.isEmpty() && !repoList.contains(tableView.getSelectionModel().getSelectedItem())) {
            tableView.getSelectionModel().select(0);
        }
        repoListFooter.setText(Messages.get("repo.list.footer", repoList.size()));
    }

    private void updateHeaderCount() {
        MultiRepositoryConfig currentRepo = multiRepoManager.getCurrentRepo();
        headerCountLabel.setText(Messages.get("repo.header.count",
                configRegistry.getRepoConfigMap().size(),
                currentRepo == null ? "-" : currentRepo.getRepo()));
    }

    private static String typeText(MultiRepositoryConfig repo) {
        return EasyRepoConstant.REPO_TYPE_SVN.equals(repo.getType()) ? "SVN" : "Git";
    }

    private String branchOf(MultiRepositoryConfig repo) {
        try {
            if (repo.getRepositoryConfig() == null || repo.getRepositoryConfig().getLocalRepoRoot() == null) {
                return "";
            }
            LocalRepoInfo info = EasyRepoReaderFactory.getLocalRepositoryInfoReader(repo.getType())
                    .read(repo.getRepositoryConfig().getLocalRepoRoot());
            return info.getBranchName() == null ? "" : info.getBranchName();
        } catch (Exception e) {
            return "";
        }
    }

    /**
     * 显示提示信息
     */
    static void showAlert(Alert.AlertType alertType, String title, String message) {
        Alert alert = com.easy.deploy.ui.component.common.EasyAlert.create(alertType);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }

    /**
     * 添加事件
     */
    public void addEasyRepoChangedListener(EasyRepoChangedListener listener) {
        this.listeners.add(listener);
    }

    private void fireEasyRepoChangedEvent(MultiRepositoryConfig newRepo) {
        for (EasyRepoChangedListener listener : this.listeners) {
            listener.onEasyRepoChanged(new EasyRepoChangedEvent(newRepo));
        }
    }
}
