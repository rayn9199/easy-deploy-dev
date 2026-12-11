package com.easy.deploy.ui.component.common;

import javafx.scene.control.TableView;

public final class ResponsiveTableColumns {
    private ResponsiveTableColumns() {
    }

    public static void bind(TableView<?> tableView, double... ratios) {
        if (tableView.getColumns().size() != ratios.length) {
            throw new IllegalArgumentException("Column and ratio counts must match");
        }
        Runnable resizeColumns = () -> {
            double width = Math.max(0, tableView.getWidth());
            for (int i = 0; i < ratios.length; i++) {
                tableView.getColumns().get(i).setPrefWidth(width * ratios[i]);
            }
        };
        tableView.widthProperty().addListener((observable, oldWidth, newWidth) -> resizeColumns.run());
        resizeColumns.run();
    }
}
