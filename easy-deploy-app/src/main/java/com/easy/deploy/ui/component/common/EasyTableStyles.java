package com.easy.deploy.ui.component.common;

import com.easy.deploy.core.i18n.Messages;

import com.easy.deploy.core.reader.constant.EasyCommitActionEnum;
import com.easy.deploy.ui.theme.EasyTheme;
import javafx.scene.control.*;
import javafx.util.Callback;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 表格样式工厂类
 *
 * 统一管理所有TableView的样式，悬停与选中效果由全局样式表（easy-deploy.css）
 * 的 :hover / :selected 伪类提供，不再通过鼠标事件拼接内联样式。
 */
public final class EasyTableStyles {

    // 样式类常量（语义色在 easy-deploy.css 中定义）
    private static final String CLASS_ACTION_MODIFY = "cell-action-modify";
    private static final String CLASS_ACTION_ADD = "cell-action-add";
    private static final String CLASS_ACTION_DELETE = "cell-action-delete";
    private static final String CLASS_TEXT_ERROR = "cell-text-error";

    private EasyTableStyles() {}

    /**
     * 沿用 JavaFX 的弹性列宽计算。直接安装约束策略会禁用横向滚动条，
     * 即使各列的最小宽度之和已经超出表格。通过普通回调保留原生的溢出滚动。
     */
    public static void fitScrollableColumns(TableView<?> table) {
        table.setColumnResizePolicy(change -> {
            // 手动拉宽列时允许超出视口，便于查看长路径或提交说明。
            if (change.getColumn() != null) {
                return TableView.UNCONSTRAINED_RESIZE_POLICY.call(change);
            }
            return TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN.call(change);
        });
    }

    /**
     * 创建TableRow工厂。悬停与选中效果统一由 CSS :hover / :selected 呈现。
     */
    public static <T> Callback<TableView<T>, TableRow<T>> createHoverRowFactory() {
        return tv -> new TableRow<>();
    }

    /**
     * 创建操作类型单元格工厂（单个操作）
     * 根据操作类型显示不同语义色
     */
    public static <T> Callback<TableColumn<T, EasyCommitActionEnum>, TableCell<T, EasyCommitActionEnum>> createActionCellFactory() {
        return col -> new TableCell<T, EasyCommitActionEnum>() {
            @Override
            protected void updateItem(EasyCommitActionEnum action, boolean empty) {
                super.updateItem(action, empty);
                getStyleClass().removeAll(CLASS_ACTION_MODIFY, CLASS_ACTION_ADD, CLASS_ACTION_DELETE);
                if (empty || action == null) {
                    setText(null);
                    setGraphic(null);
                    return;
                }
                Label tag = new Label(actionLabel(action));
                tag.getStyleClass().addAll("tag", switch (action) {
                    case ADD -> "success";
                    case DELETE, REPLACE -> "error";
                    default -> "info";
                });
                setText(null);
                setGraphic(tag);
                getStyleClass().add(actionStyleClass(action));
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
                            .map(EasyTableStyles::actionLabel)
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
     * true/false 显示本地化的是/否，false 附加错误语义色
     */
    public static <T> Callback<TableColumn<T, Boolean>, TableCell<T, Boolean>> createBooleanCellFactory() {
        return col -> new TableCell<T, Boolean>() {
            @Override
            protected void updateItem(Boolean value, boolean empty) {
                super.updateItem(value, empty);
                getStyleClass().remove(CLASS_TEXT_ERROR);
                if (empty || value == null) {
                    setText(null);
                } else {
                    setText(Messages.get(value ? "file.compiled.yes" : "file.compiled.no"));
                    getStyleClass().add("text-secondary");
                }
            }
        };
    }

    /**
     * 创建长文本单元格工厂：中间省略，完整内容放入 Tooltip，技术数据使用等宽字体。
     * 适用于地址、提交号、路径等列。
     */
    public static <T> Callback<TableColumn<T, String>, TableCell<T, String>> createEllipsisCellFactory(boolean mono) {
        return col -> new TableCell<T, String>() {
            {
                setTextOverrun(javafx.scene.control.OverrunStyle.CENTER_ELLIPSIS);
                if (mono) {
                    getStyleClass().add(EasyTheme.MONO);
                }
            }

            @Override
            protected void updateItem(String value, boolean empty) {
                super.updateItem(value, empty);
                setText(empty ? null : value);
                setTooltip(null);
                updateTooltip();
            }

            @Override
            protected void layoutChildren() {
                super.layoutChildren();
                updateTooltip();
            }

            private void updateTooltip() {
                String value = getItem();
                if (isEmpty() || value == null) {
                    setTooltip(null);
                    return;
                }
                double availableWidth = getWidth() - getInsets().getLeft() - getInsets().getRight();
                if (availableWidth <= 0) {
                    return;
                }
                javafx.scene.text.Text measurement = new javafx.scene.text.Text(value);
                measurement.setFont(getFont());
                boolean truncated = measurement.getLayoutBounds().getWidth() > availableWidth + 1;
                if (truncated && getTooltip() == null) {
                    Tooltip tooltip = new Tooltip(value);
                    tooltip.setShowDelay(javafx.util.Duration.millis(300));
                    setTooltip(tooltip);
                } else if (!truncated) {
                    setTooltip(null);
                }
            }
        };
    }

    public static <T> Callback<TableColumn<T, String>, TableCell<T, String>> createRevisionCellFactory() {
        return column -> new TableCell<>() {
            {
                getStyleClass().add(EasyTheme.MONO);
            }

            @Override
            protected void updateItem(String revision, boolean empty) {
                super.updateItem(revision, empty);
                if (empty || revision == null) {
                    setText(null);
                    setTooltip(null);
                    return;
                }
                boolean shortened = revision.length() > 7;
                setText(shortened ? revision.substring(0, 7) : revision);
                setTooltip(shortened ? new Tooltip(revision) : null);
            }
        };
    }

    private static String actionLabel(EasyCommitActionEnum action) {
        return switch (action) {
            case ADD -> Messages.get("file.action.add");
            case DELETE -> Messages.get("file.action.delete");
            case MODIFY -> Messages.get("file.action.modify");
            case REPLACE -> Messages.get("file.action.replace");
            case CONFLICT -> Messages.get("file.action.conflict");
        };
    }

    /**
     * 获取操作类型对应的语义样式类
     */
    private static String actionStyleClass(EasyCommitActionEnum action) {
        if (action == null) {
            return CLASS_ACTION_MODIFY;
        }
        return switch (action) {
            case ADD -> CLASS_ACTION_ADD;
            case DELETE, REPLACE -> CLASS_ACTION_DELETE;
            default -> CLASS_ACTION_MODIFY;
        };
    }
}
