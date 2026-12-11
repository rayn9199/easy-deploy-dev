package com.easy.deploy.ui.component.common;

import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.ui.theme.EasyTheme;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;

/**
 * 可复用的安全确认弹窗：对象名称与影响范围明确，取消为默认选择，防重复提交。
 */
public final class EasyConfirmDialog {

    private EasyConfirmDialog() {
    }

    /**
     * 危险操作确认：明确对象与影响，取消按钮为默认焦点，返回 true 表示确认执行。
     *
     * @param objectName 被操作对象名称（如服务器名、仓库名）
     * @param impact     影响范围说明（如“将删除 3 台服务器”）
     * @param confirmText 确认按钮文案（明确动作，如“删除”）
     */
    public static boolean confirmDanger(Window owner, String title, String objectName, String impact,
                                        String confirmText) {
        Stage dialog = new Stage();
        dialog.setTitle(title);
        dialog.initModality(Modality.WINDOW_MODAL);
        dialog.initOwner(owner);

        Label objectLabel = new Label(objectName != null ? objectName : "");
        objectLabel.getStyleClass().add("mono");
        Label impactLabel = new Label(impact != null ? impact : "");
        impactLabel.setWrapText(true);

        boolean[] confirmed = {false};
        Button confirmButton = new Button(confirmText);
        confirmButton.getStyleClass().add(EasyTheme.BTN_DANGER);
        Button cancelButton = new Button(Messages.get("common.cancel"));
        // 危险操作：默认焦点在取消按钮，Enter 不会误触发
        cancelButton.setDefaultButton(true);
        confirmButton.setOnAction(event -> {
            // 防重复提交
            confirmButton.setDisable(true);
            confirmed[0] = true;
            dialog.close();
        });
        cancelButton.setCancelButton(true);
        cancelButton.setOnAction(event -> dialog.close());

        HBox actions = new HBox(10, cancelButton, confirmButton);
        actions.setAlignment(Pos.CENTER_RIGHT);

        VBox content = new VBox(12, objectLabel, impactLabel, actions);
        content.setPadding(new Insets(18));
        content.getStyleClass().add("dialog-surface");

        Scene scene = new Scene(content, 480, 200);
        EasyTheme.apply(scene);
        dialog.setScene(scene);
        dialog.showAndWait();
        return confirmed[0];
    }
}
