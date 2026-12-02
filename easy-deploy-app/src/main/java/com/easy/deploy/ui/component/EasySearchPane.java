package com.easy.deploy.ui.component;

import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import com.easy.deploy.ui.constant.UIConstant;

import java.time.LocalDate;

public class EasySearchPane {

    private TextField searchField;

    public EasySearchPane() {

    }

    public HBox show() {
        this.searchField = new TextField();
        this.searchField.setMinWidth(UIConstant.FRAME_WIDTH * UIConstant.LEFT_PAN_WIDTH);
        this.searchField.setPromptText("支持使用&和|搜索，表示and和or，可组合使用，&优先级高于|，不支持括号");
        this.searchField.setStyle("-fx-focus-color: transparent; -fx-padding: 5 0 5 5;");
        this.searchField.focusedProperty().addListener((obs, oldValue, newValue) -> {
//            if (newValue) {
//                searchField.setStyle("-fx-border-color: transparent;-fx-border-insets: 0;");
//            } else {
//                searchField.setStyle("");
//            }
        });
//        Label fromLabel = new Label("From:");
//        Label toLabel = new Label("To:");
//        DatePicker fromDatePicker = new DatePicker();
//        fromDatePicker.setValue(LocalDate.now().minusMonths(1));
//        DatePicker toDatePicker = new DatePicker();
//        toDatePicker.setValue(LocalDate.now());
//        HBox box = new HBox(this.searchField, fromLabel, fromDatePicker, toLabel, toDatePicker);
        HBox box = new HBox(this.searchField);
        box.setSpacing(10);
        return box;
    }

    public TextField getSearchField() {
        return searchField;
    }
}
