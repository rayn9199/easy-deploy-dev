package com.easy.deploy.ui.component.menu.idea;

import com.easy.deploy.ui.theme.EasyTheme;

import com.easy.deploy.core.i18n.Messages;

import com.easy.deploy.core.reader.beans.config.MultiRepositoryConfig;
import com.easy.deploy.core.reader.beans.idea.EasyIdeaVersion;
import com.easy.deploy.core.reader.manager.MultiRepoManager;
import com.easy.deploy.core.reader.manager.idea.EasyIdeaGlobalConfigManager;
import com.easy.deploy.core.reader.manager.idea.EasyIdeaProjectConfigManager;
import javafx.geometry.Insets;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;
import com.easy.deploy.ui.event.EasyIdeaVersionChangedEvent;
import com.easy.deploy.ui.event.EasyIdeaVersionChangedListener;

import java.util.ArrayList;
import java.util.List;

public class EasyIdeaSettingMenu {
    private final Stage ownerStage;

    private final List<EasyIdeaVersionChangedListener> listeners = new ArrayList<>();

    public EasyIdeaSettingMenu(Stage ownerStage) {
        this.ownerStage = ownerStage;
    }

    public void popupSettingMenu() {
        // 创建一个新的窗口（Stage）
        Stage settingsStage = new Stage();

        // 设置窗口的标题
        settingsStage.setTitle(Messages.get("idea.title"));

        // 设置窗口为模态窗口（阻塞主窗口的交互）
        settingsStage.initModality(Modality.WINDOW_MODAL);
        settingsStage.initOwner(ownerStage); // 设置父窗口为主窗口

        // 设置界面的内容
        VBox layout = new VBox(10);
        layout.setStyle("-fx-padding: 20; -fx-alignment: center;");

        // 创建网格布局
        GridPane gridPane = new GridPane();
        gridPane.setPadding(new Insets(20));
        gridPane.setHgap(10);
        gridPane.setVgap(10);

        // 添加控件
        Label repoNameLabel = new Label(Messages.get("idea.version"));
        ComboBox<EasyIdeaVersion> ideaVersionCombox = new ComboBox<>();
        // 设置单元格工厂来定义如何显示Idea版本名称
        ideaVersionCombox.setCellFactory(param -> new ListCell<EasyIdeaVersion>() {
            @Override
            protected void updateItem(EasyIdeaVersion version, boolean empty) {
                super.updateItem(version, empty);
                if (empty || version == null) {
                    setText("");
                } else {
                    setText(version.getName());
                }
            }
        });
        ideaVersionCombox.setButtonCell(new ListCell<EasyIdeaVersion>() {
            @Override
            protected void updateItem(EasyIdeaVersion version, boolean empty) {
                super.updateItem(version, empty);
                if (empty || version == null) {
                    setText("");
                } else {
                    setText(version.getName());
                }
            }
        });
        ideaVersionCombox.setMinWidth(300);
        ideaVersionCombox.setEditable(false); // 设置为可编辑，用户也可以输入自定义仓库名称
        EasyIdeaGlobalConfigManager ideaGlobalManager = EasyIdeaGlobalConfigManager.getInstance();
        List<EasyIdeaVersion> ideaVersionList = ideaGlobalManager.getIdeaVersionList();
        for (EasyIdeaVersion version : ideaVersionList) {
            ideaVersionCombox.getItems().add(version);
        }
        EasyIdeaVersion currentIdeaVersion = ideaGlobalManager.getCurrentIdeaVersion();
        if (currentIdeaVersion == null) {
            ideaVersionCombox.setValue(ideaVersionList.get(0));
        } else {
            ideaVersionCombox.setValue(currentIdeaVersion);
        }
        Label localDirLabel = new Label(Messages.get("idea.configDir"));
        Label localDirTextLabel = new Label();
        localDirTextLabel.setText(ideaVersionList.get(0).getPath());
        ideaVersionCombox.setOnAction(event -> {
            EasyIdeaVersion version = ideaVersionCombox.getValue();
            localDirTextLabel.setText(version.getPath());
        });

        gridPane.add(repoNameLabel, 0, 0);
        gridPane.add(ideaVersionCombox, 1, 0);
        gridPane.add(localDirLabel, 0, 1);
        gridPane.add(localDirTextLabel, 1, 1);

        Button saveButton = new Button(Messages.get("common.saveSettings"));
        gridPane.add(saveButton, 1, 4, 3, 1);




        saveButton.setOnAction(event -> {
            ideaGlobalManager.changeCurrentIdeaVersion(ideaVersionCombox.getValue());
            com.easy.deploy.util.SpringContextUtil.getBean(EasyIdeaProjectConfigManager.class).refresh();
            settingsStage.close();
            Alert alert = com.easy.deploy.ui.component.common.EasyAlert.create(Alert.AlertType.INFORMATION);
            alert.setTitle(Messages.get("common.saveSuccess"));
            alert.setHeaderText(null);
            alert.setContentText(Messages.get("common.settingsSaved"));
            alert.showAndWait();
        });

        // 创建场景和设置
        com.easy.deploy.ui.component.common.WindowChrome.installWithHeader(settingsStage, gridPane, 600, 250);

        Button closeButton = new Button("Close");
        closeButton.setOnAction(event -> settingsStage.close()); // 关闭设置窗口
        layout.getChildren().addAll( closeButton);

        // 显示设置窗口
        settingsStage.show();
    }

    /**
     * 添加事件
     */
    public void addEasyRepoChangedListener(EasyIdeaVersionChangedListener listener) {
        this.listeners.add(listener);
    }

    private void fireEasyRepoChangedEvent(EasyIdeaVersion ideaVersion) {
        for (EasyIdeaVersionChangedListener listener : this.listeners) {
            listener.onIdeaVersionChanged(new EasyIdeaVersionChangedEvent(ideaVersion));
        }
    }

}
