package com.easy.deploy.mcp.network;

import com.easy.deploy.mcp.support.EasyMcpJson;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Only store release metadata. Paths, upload IDs, task output and progress logs stay out of SQLite. */
final class DeploymentHistory {
    static final Set<String> OPERATIONS = Set.of("deploy_files", "deploy_changes", "deploy_batch",
            "deploy_template", "hot_reload", "rollback");
    private final McpStore store;

    DeploymentHistory(McpStore store) {
        this.store = store;
        store.withConnection(connection -> {
            try (var sql = connection.createStatement()) {
                sql.executeUpdate("""
                        CREATE TABLE IF NOT EXISTS deployment_history (
                            task_id TEXT PRIMARY KEY, client_id TEXT NOT NULL,
                            started INTEGER NOT NULL, summary TEXT NOT NULL
                        )
                        """);
            }
            return null;
        });
    }

    static Map<String, Object> details(Object result) {
        if (!(result instanceof Map<?, ?> output)) return Map.of();
        List<?> entries = output.get("results") instanceof List<?> list ? list : List.of(output);
        if (entries.isEmpty() && output.containsKey("hostId")) entries = List.of(output);
        List<Map<String, Object>> targets = new ArrayList<>();
        int files = 0;
        int completed = 0;
        for (Object item : entries) {
            if (!(item instanceof Map<?, ?> entry)) continue;
            Map<String, Object> target = new LinkedHashMap<>();
            if (entry.get("hostId") instanceof Integer hostId) target.put("hostId", hostId);
            if (entry.get("backupTaskId") instanceof String backup && backup.matches("[0-9]{1,20}")) {
                target.put("backupTaskId", backup);
            }
            int count = size(entry.get("restoredFiles")) + size(entry.get("failedFiles"));
            int changed = size(entry.get("restoredFiles"));
            if (entry.get("files") instanceof List<?> rows) {
                count += rows.size();
                for (Object row : rows) {
                    if (row instanceof Map<?, ?> file && Boolean.TRUE.equals(file.get("uploaded"))) changed++;
                }
            }
            target.put("fileCount", count);
            target.put("changedCount", changed);
            target.put("success", Boolean.TRUE.equals(entry.get("success")));
            targets.add(target);
            files += count;
            completed += changed;
        }
        var summary = new LinkedHashMap<String, Object>();
        if (output.get("skipped") instanceof Integer skipped) summary.put("skipped", skipped);
        summary.put("fileCount", files);
        summary.put("changedCount", completed);
        summary.put("hostCount", targets.stream().map(t -> t.get("hostId")).filter(id -> id != null).distinct().count());
        if (targets.size() == 1 && targets.getFirst().containsKey("backupTaskId")) {
            summary.put("backupTaskId", targets.getFirst().get("backupTaskId"));
        }
        summary.put("targets", targets);
        return summary;
    }

    private static int size(Object value) {
        return value instanceof List<?> list ? list.size() : 0;
    }

    void save(String owner, Map<String, Object> summary) {
        store.withConnection(connection -> {
            connection.setAutoCommit(false);
            try (var insert = connection.prepareStatement("INSERT INTO deployment_history VALUES (?, ?, ?, ?)");
                 var trim = connection.createStatement()) {
                insert.setString(1, (String) summary.get("taskId"));
                insert.setString(2, owner);
                insert.setLong(3, (long) summary.get("time"));
                insert.setString(4, EasyMcpJson.mapper().writeValueAsString(summary));
                insert.executeUpdate();
                trim.executeUpdate("""
                        DELETE FROM deployment_history WHERE rowid IN
                        (SELECT rowid FROM deployment_history ORDER BY rowid DESC LIMIT -1 OFFSET 500)
                        """);
                connection.commit();
            } catch (JsonProcessingException e) {
                throw new SQLException(e);
            }
            return null;
        });
    }

    List<Map<String, Object>> find(String owner, String taskId, int limit) {
        return store.withConnection(connection -> {
            List<Map<String, Object>> records = new ArrayList<>();
            try (var query = connection.prepareStatement("""
                    SELECT summary FROM deployment_history WHERE client_id = ? AND (? IS NULL OR task_id = ?)
                    ORDER BY started DESC, rowid DESC LIMIT ?
                    """)) {
                query.setString(1, owner);
                query.setString(2, taskId);
                query.setString(3, taskId);
                query.setInt(4, limit);
                try (var rows = query.executeQuery()) {
                    while (rows.next()) {
                        records.add(EasyMcpJson.mapper().readValue(rows.getString(1), new TypeReference<>() {}));
                    }
                }
            } catch (JsonProcessingException e) {
                throw new SQLException(e);
            }
            return records;
        });
    }
}
