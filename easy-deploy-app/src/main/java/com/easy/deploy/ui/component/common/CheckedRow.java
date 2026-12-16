package com.easy.deploy.ui.component.common;

import javafx.beans.property.BooleanProperty;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.WeakChangeListener;
import javafx.css.PseudoClass;
import javafx.scene.control.TableRow;

import java.util.function.Function;

/** Mirrors the checkbox state independently of the row used for keyboard focus. */
public final class CheckedRow<T> extends TableRow<T> {
    private static final PseudoClass CHECKED = PseudoClass.getPseudoClass("checked");
    private final ChangeListener<Boolean> mark = (obs, old, value) -> pseudoClassStateChanged(CHECKED, value);
    private final WeakChangeListener<Boolean> listener = new WeakChangeListener<>(mark);
    private final Function<T, BooleanProperty> property;
    private BooleanProperty checked;

    public CheckedRow(Function<T, BooleanProperty> property) {
        this.property = property;
    }

    @Override
    protected void updateItem(T item, boolean empty) {
        if (checked != null) checked.removeListener(listener);
        super.updateItem(item, empty);
        checked = empty || item == null ? null : property.apply(item);
        if (checked != null) checked.addListener(listener);
        pseudoClassStateChanged(CHECKED, checked != null && checked.get());
    }
}
