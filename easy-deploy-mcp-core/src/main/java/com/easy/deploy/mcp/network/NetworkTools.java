package com.easy.deploy.mcp.network;

import com.easy.deploy.mcp.network.McpApi.Client;
import com.easy.deploy.mcp.network.McpApi.Role;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Discovery and invocation share the same allowlist, including accepted argument names. */
final class NetworkTools {
    private NetworkTools() {}

    record Tool(String name, String description, Map<String, ?> properties, List<String> required) {
        Map<String, Object> schema() {
            Map<String, Object> input = new LinkedHashMap<>();
            input.put("type", "object");
            input.put("additionalProperties", false);
            input.put("properties", properties);
            input.put("required", required);
            if (properties.containsKey("localFiles")) {
                input.put("oneOf", List.of(Map.of("required", List.of("fileIds")),
                        Map.of("required", List.of("localFiles"))));
            }
            return Map.of("name", name, "description", description, "inputSchema", input);
        }
    }

    static List<Tool> allowed(Client client, boolean local) {
        List<Tool> tools = new ArrayList<>();
        tools.add(new Tool("list_servers", "List authorized servers and the permitted remote directory.",
                Map.of(), List.of()));
        if (client.hostIds().isEmpty() || client.remoteRoot() == null || client.remoteRoot().isBlank()) {
            return tools;
        }
        var host = Map.of("type", List.of("integer", "string"),
                "description", "Server ID from list_servers, or an unambiguous display name or IP.");
        var path = Map.of("type", "string", "description", "Absolute path inside remoteRoot. No links or globs.");
        var required = List.of("host", "path");
        tools.add(new Tool("list_remote_dir", "List up to 500 directory entries.",
                Map.of("host", host, "path", path), required));
        tools.add(new Tool("read_remote_file", "Read a bounded UTF-8 file prefix.",
                Map.of("host", host, "path", path, "maxBytes", limit(65536, 1048576)), required));
        tools.add(new Tool("tail_log", "Return the latest lines of a log.",
                Map.of("host", host, "path", path, "lines", limit(100, 1000)), required));
        tools.add(new Tool("list_backups", "List authorized backup tasks, optionally for one server.",
                Map.of("host", host), List.of()));
        if (client.role() == Role.DEVELOPER || client.role() == Role.OPERATOR) {
            Map<String, Object> properties = new LinkedHashMap<>();
            properties.put("host", host);
            properties.put("remoteDir", path);
            properties.put("dryRun", Map.of("type", "boolean", "default", true));
            properties.put("fileIds", strings("File IDs returned by POST /upload.", 16));
            boolean paths = local && client.localRoot() != null && !client.localRoot().isBlank();
            if (paths) {
                properties.put("localFiles", strings("Absolute file paths within the authorized local directory.", 16));
            }
            tools.add(new Tool("deploy_files", "Preview by default. Set dryRun=false for desktop approval, backup and deployment.",
                    properties, paths ? List.of("host", "remoteDir") : List.of("host", "remoteDir", "fileIds")));
        }
        if (client.role() == Role.OPERATOR) {
            tools.add(new Tool("rollback", "Request desktop approval to restore a task. Newly created files are deleted.",
                    Map.of("backupTaskId", Map.of("type", "string", "description", "Task ID from list_backups."),
                            "files", strings("Exact source paths from this backup. Omit to restore the entire task.", 500)),
                    List.of("backupTaskId")));
        }
        return tools;
    }

    private static Map<String, Object> limit(int defaultValue, int maximum) {
        return Map.of("type", "integer", "minimum", 1, "maximum", maximum, "default", defaultValue);
    }

    private static Map<String, Object> strings(String description, int maximum) {
        return Map.of("type", "array", "items", Map.of("type", "string"), "minItems", 1,
                "maxItems", maximum, "uniqueItems", true, "description", description);
    }
}
