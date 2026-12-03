package com.easy.deploy.ui.component.common;

import com.easy.deploy.core.i18n.Messages;

import com.easy.deploy.core.reader.constant.EasyCommitActionEnum;
import javafx.scene.control.*;
import javafx.util.Callback;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 表格样式工厂类
 *
 * 统一管理所有TableView的样式，包括：
 * - 行悬停效果
 * - 行选中效果
 * - 单元格渲染
 *
 * 优化收益：减少重复代码150行，样式统一维护
 */
public final class EasyTableStyles {

    // 样式常量
    private static final String STYLE_HOVER = "-fx-background-color: rgba(208,232,252,0.4);-fx-border-width: 0 0 0 0;";
    private static final String STYLE_SELECTED = "-fx-background-color: rgb(204,231,254);-fx-border-width: 0 0 0 0;";
    private static final String STYLE_SELECTED_HOVER = "-fx-background-color: rgb(204,231,254);-fx-border-color:rgb(133,193,245);-fx-border-width: 1 1 1 1";
    private static final String STYLE_NORMAL = "-fx-background-color:transparent;-fx-border-width: 0 0 0 0;";

    // 颜色常量
    private static final String COLOR_MODIFY = "-fx-text-fill: #3a3abd;";
    private static final String COLOR_ADD = "-fx-text-fill: #b133ce;";
    private static final String COLOR_DELETE = "-fx-text-fill: #c73333;";
    private static final String COLOR_DEFAULT = "-fx-text-fill: #242426;";
    private static final String COLOR_ERROR = "-fx-text-fill: #d52d2d;";
    private static final String BORDER_NONE = "-fx-border-width: 0 0 0 0;";

    private EasyTableStyles() {}

    /**
     * 创建带悬停效果的TableRow工厂
     * 适用于所有TableView
     */
    public static <T> Callback<TableView<T>, TableRow<T>> createHoverRowFactory() {
        return tv -> new TableRow<T>() {
            {
                // 鼠标进入
                setOnMouseEntered(e -> {
                    if (getItem() != null && !isEmpty()) {
                        setStyle(isSelected() ? STYLE_SELECTED_HOVER : STYLE_HOVER);
                    }
                });
                // 鼠标离开
                setOnMouseExited(e -> {
                    if (getItem() != null && !isEmpty()) {
                        setStyle(isSelected() ? STYLE_SELECTED : STYLE_NORMAL);
                    }
                });
                // 选中状态变化
                selectedProperty().addListener((obs, was, is) -> {
                    if (getItem() != null && !isEmpty()) {
                        setStyle(is ? STYLE_SELECTED : STYLE_NORMAL);
                    }
                });
            }

            @Override
            protected void updateItem(T item, boolean empty) {
                super.updateItem(item, empty);
                if (item == null || empty) {
                    setStyle("");
                }
            }
        };
    }

    /**
     * 创建操作类型单元格工厂（单个操作）
     * 根据操作类型显示不同颜色
     */
    public static <T> Callback<TableColumn<T, EasyCommitActionEnum>, TableCell<T, EasyCommitActionEnum>> createActionCellFactory() {
        return col -> new TableCell<T, EasyCommitActionEnum>() {
            @Override
            protected void updateItem(EasyCommitActionEnum action, boolean empty) {
                super.updateItem(action, empty);
                if (empty || action == null) {
                    setText(null);
                    setStyle("");
                    return;
                }
                setText(action.getValue());
                String color = getActionColor(action);
                setStyle(color + BORDER_NONE);
            }
        };
    }

    /**
     * 创建操作类型集合单元格工厂
     * 用于显示多个操作类型
     */
    public static <T> Callback<TableColumn<T, Set<EasyCommitActionEnum>>, TableCell<T, Set<EasyCommitActionEnum>>> createActionSetCellFactory() {
        return col -> new TableCell<T, Set<EasyCommitActionEnum>>() {
            @Override
            protected void updateItem(Set<EasyCommitActionEnum> actions, boolean empty) {
                super.updateItem(actions, empty);
                if (empty || actions == null) {
                    setText(null);
                } else {
                    setText(actions.stream()
                            .map(EasyCommitActionEnum::getValue)
                            .collect(Collectors.joining(",")));
                }
            }
        };
    }

    /**
     * 创建日期单元格工厂（默认格式）
     */
    public static <T> Callback<TableColumn<T, Date>, TableCell<T, Date>> createDateCellFactory() {
        return createDateCellFactory(Messages.get("ui.dateTimePattern"));
    }

    /**
     * 创建日期单元格工厂（自定义格式）
     */
    public static <T> Callback<TableColumn<T, Date>, TableCell<T, Date>> createDateCellFactory(String pattern) {
        return col -> new TableCell<T, Date>() {
            private final SimpleDateFormat sdf = new SimpleDateFormat(pattern);

            @Override
            protected void updateItem(Date date, boolean empty) {
                super.updateItem(date, empty);
                if (empty || date == null) {
                    setText(null);
                } else {
                    try {
                        setText(sdf.format(date));
                    } catch (Exception e) {
                        setText(date.toString());
                    }
                }
            }
        };
    }

    /**
     * 创建布尔值单元格工厂（如编译状态）
     * true显示默认色，false显示红色
     */
    public static <T> Callback<TableColumn<T, Boolean>, TableCell<T, Boolean>> createBooleanCellFactory() {
        return col -> new TableCell<T, Boolean>() {
            @Override
            protected void updateItem(Boolean value, boolean empty) {
                super.updateItem(value, empty);
                if (empty || value == null) {
                    setText(null);
                    setStyle("");
                } else {
                    setText(String.valueOf(value));
                    setStyle((value ? COLOR_DEFAULT : COLOR_ERROR) + BORDER_NONE);
                }
            }
        };
    }

    /**
     * 获取操作类型对应的颜色
     */
    private static String getActionColor(EasyCommitActionEnum action) {
        if (action == null) {
            return COLOR_MODIFY;
        }
        switch (action) {
            case MODIFY:
                return COLOR_MODIFY;
            case ADD:
                return COLOR_ADD;
            case DELETE:
            case REPLACE:
                return COLOR_DELETE;
            default:
                return COLOR_MODIFY;
        }
    }
}
