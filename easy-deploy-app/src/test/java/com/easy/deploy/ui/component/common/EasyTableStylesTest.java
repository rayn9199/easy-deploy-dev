package com.easy.deploy.ui.component.common;

import com.easy.deploy.core.reader.beans.CommitLogEntity;
import com.easy.deploy.ui.component.EasyCommitLogPan;
import com.easy.deploy.ui.theme.EasyTheme;
import javafx.application.Platform;
import javafx.geometry.Orientation;
import javafx.scene.Scene;
import javafx.scene.control.ScrollBar;
import javafx.scene.control.TableView;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import org.junit.jupiter.api.Test;

import java.awt.GraphicsEnvironment;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class EasyTableStylesTest {
    @Test
    void scrollbarsFollowContentAndHaveVisibleThumbs() throws Exception {
        assumeTrue(System.getenv("DISPLAY") != null || !GraphicsEnvironment.isHeadless(), "JavaFX needs a display or Xvfb");
        FutureTask<Void> check = new FutureTask<>(() -> {
            EasyCommitLogPan pane = new EasyCommitLogPan();
            pane.show();
            var commit = new CommitLogEntity("abcd1234", Set.of(), "Author", "Message", new Date(), List.of());
            pane.displayCommits(List.of(commit));
            var table = pane.getTableView();
            table.setFixedCellSize(38);
            StackPane root = new StackPane(table);
            root.getStyleClass().add("workspace-root");
            EasyTheme.apply(new Scene(root, 720, 260));

            // The selection marker must not introduce horizontal overflow.
            layout(root, 720);
            ScrollBar vertical = bar(table, Orientation.VERTICAL);
            ScrollBar horizontal = bar(table, Orientation.HORIZONTAL);
            assertFalse(vertical.isVisible());
            assertFalse(horizontal.isVisible());

            pane.displayCommits(Collections.nCopies(200, commit));
            layout(root, 720);
            assertVisibleThumb(vertical);
            assertFalse(horizontal.isVisible());

            layout(root, 450);
            assertVisibleThumb(horizontal);
            layout(root, 720);
            assertFalse(horizontal.isVisible());

            table.resizeColumn(table.getColumns().get(1), 150);
            layout(root, 720);
            assertVisibleThumb(horizontal);
            return null;
        });
        try {
            Platform.runLater(check);
        } catch (IllegalStateException toolkitNotStarted) {
            Platform.startup(check);
        }
        check.get(15, TimeUnit.SECONDS);
    }

    private static void layout(StackPane root, double width) {
        root.resize(width, 260);
        root.applyCss();
        root.layout();
    }

    private static ScrollBar bar(TableView<?> table, Orientation direction) {
        return table.lookupAll(".scroll-bar").stream().map(ScrollBar.class::cast)
                .filter(bar -> bar.getOrientation() == direction).findFirst().orElseThrow();
    }

    private static void assertVisibleThumb(ScrollBar bar) {
        assertTrue(bar.isVisible(), bar.getOrientation().name());
        Region thumb = (Region) bar.lookup(".thumb");
        var insets = thumb.getBackground().getFills().getFirst().getInsets();
        assertTrue(thumb.getWidth() - insets.getLeft() - insets.getRight() >= 6);
        assertTrue(thumb.getHeight() - insets.getTop() - insets.getBottom() >= 6);
    }
}
