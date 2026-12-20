package com.easy.deploy.ui.mcp;

import com.easy.deploy.mcp.network.McpApi.Approval;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Region;

import java.util.Set;
import java.util.regex.Pattern;

import static com.easy.deploy.ui.mcp.McpDialog.*;

final class McpReview {
    private static final Pattern INVISIBLE = Pattern.compile("[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}]");
    private static final Set<String> RELEASE = Set.of("deploy_batch", "deploy_changes", "deploy_template", "hot_reload");
    record Detail(String action, String value) {}

    private McpReview() {}

    static ScrollPane content(Approval request) {
        GridPane grid = grid();
        grid.getStyleClass().add("mcp-form");
        add(grid, "client", visible(request.client()));
        add(grid, "operation", visible(request.operation()));
        add(grid, "target", visible(request.target()));
        request.details().lines().forEach(line -> {
            Detail detail = parse(request.operation(), line);
            add(grid, detail.action(), detail.value());
        });
        return scroll(grid);
    }

    private static void add(GridPane grid, String key, String value) {
        Label title = label(text(key), key.equals("DELETE") ? "text-error" : "field-hint");
        Label body = label(value, "mono");
        body.setMinWidth(0);
        body.setMinHeight(Region.USE_PREF_SIZE);
        grid.addRow(grid.getRowCount(), title, body);
    }

    /** Restrict action labels to their own operations. A file name can itself start with "DELETE ". */
    static Detail parse(String operation, String line) {
        int split = line.indexOf(' ');
        String prefix = split < 0 ? "" : line.substring(0, split);
        boolean change = switch (prefix) {
            case "ADD", "UPDATE" -> RELEASE.contains(operation);
            case "RELOAD" -> operation.equals("hot_reload");
            case "DELETE", "RESTORE" -> operation.equals("rollback");
            default -> false;
        };
        if (change) return new Detail(prefix, visible(line.substring(split + 1)));
        return new Detail("detail", visible(line));
    }

    private static String visible(String value) {
        return INVISIBLE.matcher(value).replaceAll(match -> "⟨U+%04X⟩".formatted(match.group().codePointAt(0)));
    }
}
