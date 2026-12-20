package com.easy.deploy.mcp.network;

import com.easy.deploy.mcp.network.McpApi.Client;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Discovery and invocation share both the permission rules and the input constraints. */
final class NetworkTools {
    private NetworkTools() {}

    static final Set<String> ASYNC = Set.of("compile_files", "deploy_changes", "deploy_batch", "deploy_template",
            "hot_reload", "restart_service", "create_backup");
    private static final Map<String, ?> HOST = Map.of("type", List.of("integer", "string"),
            "description", "Numeric server ID from list_servers or an unambiguous name or IP.");
    private static final Map<String, ?> PATH = text("Absolute path inside remoteRoot. No links or globs.");
    private static final Map<String, ?> REPO = text("Repository ID from list_repositories.");
    private static final Map<String, ?> COMMIT = text("Full commit ID returned by list_commits.");
    private static final Map<String, ?> TEMPLATE = text("Exact name from list_deploy_templates.");
    private static final Map<String, ?> BACKUP = text("Task ID from list_backups.");
    private static final Map<String, ?> PREVIEW = Map.of("type", "boolean", "default", true,
            "description", "Preview by default. Set false to request desktop approval.");
    private static final Map<String, ?> BACKGROUND = Map.of("type", "boolean", "default", false,
            "description", "Return taskId immediately. Poll get_task_status.");
    private static final Map<String, ?> FILES = strings("IDs from POST /upload or compile_files.", 16);

    record Tool(String name, String description, Map<String, Map<String, ?>> properties, List<String> required) {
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
            String suffix = ASYNC.contains(name) ? " Returns taskId. Poll get_task_status for results." : "";
            return Map.of("name", name, "description", description + suffix, "inputSchema", input);
        }

        boolean valid(Map<String, Object> args) {
            if (!args.keySet().containsAll(required) || !properties.keySet().containsAll(args.keySet())) return false;
            if (properties.containsKey("localFiles") && args.containsKey("fileIds") == args.containsKey("localFiles")) {
                return false;
            }
            return args.entrySet().stream().allMatch(e -> accepts(properties.get(e.getKey()), e.getValue()));
        }
    }

    private static boolean accepts(Map<?, ?> schema, Object value) {
        Object type = schema.get("type");
        if (type instanceof List<?> types) {
            return types.stream().anyMatch(t -> accepts(Map.of("type", t), value));
        }
        return switch ((String) type) {
            case "string" -> value instanceof String s && !s.isBlank() && s.length() <= 4096;
            case "boolean" -> value instanceof Boolean;
            case "integer" -> (value instanceof Integer || value instanceof Long)
                    && ((Number) value).longValue() >= 1
                    && ((Number) value).longValue() <= (schema.get("maximum") instanceof Integer max ? max : Integer.MAX_VALUE);
            case "array" -> value instanceof List<?> items && !items.isEmpty()
                    && items.size() <= (int) schema.get("maxItems")
                    && items.stream().allMatch(v -> accepts((Map<?, ?>) schema.get("items"), v))
                    && new HashSet<>(items).size() == items.size();
            default -> false;
        };
    }

    static List<Tool> allowed(Client client, boolean local) {
        var tools = new ArrayList<Tool>();
        tools.add(new Tool("list_servers", "List authorized servers and the permitted remote directory.",
                Map.of(), List.of()));
        if (!client.repositories().isEmpty()) {
            tools.add(new Tool("list_repositories", "List authorized local Git checkouts.", Map.of(), List.of()));
            tools.add(new Tool("list_commits", "Recent commits reachable from HEAD.",
                    Map.of("repository", REPO, "limit", limit(20, 100)), List.of("repository")));
            tools.add(new Tool("get_commit_changes", "Show paths changed by a commit.",
                    Map.of("repository", REPO, "commit", COMMIT), List.of("repository", "commit")));
            tools.add(new Tool("compile_files", "Compile committed Java sources at HEAD without running build scripts.",
                    Map.of("repository", REPO, "files", strings("Repository-relative Java paths.", 16)),
                    List.of("repository", "files")));
        }
        var task = Map.<String, Map<String, ?>>of("taskId", text("Your own workflow task ID."));
        tools.add(new Tool("get_task_status", "Get state, progress and result.", task, List.of("taskId")));
        tools.add(new Tool("get_task_logs", "Read bounded task events.", task, List.of("taskId")));
        tools.add(new Tool("cancel_task", "Request cooperative cancellation. Completed writes remain.", task, List.of("taskId")));
        tools.add(new Tool("generate_deploy_report", "Summarize a deployment task.", task, List.of("taskId")));
        tools.add(new Tool("list_deployments", "Recent deployment history for this token.",
                Map.of("limit", limit(20, 100)), List.of()));
        if (!client.hostIds().isEmpty() && client.remoteRoot() != null && !client.remoteRoot().isBlank()) {
            remote(tools, client, local);
        }
        var ceiling = WorkflowCatalog.permissions(client.role());
        return tools.stream().filter(t -> ceiling.contains(t.name()) && client.permissions().contains(t.name()))
                .filter(t -> !ASYNC.contains(t.name()) || client.permissions().contains("get_task_status")).toList();
    }

    private static void remote(List<Tool> tools, Client client, boolean local) {
        var required = List.of("host", "path");
        tools.add(new Tool("list_remote_dir", "List up to 500 directory entries.",
                Map.of("host", HOST, "path", PATH), required));
        tools.add(new Tool("read_remote_file", "Read a bounded UTF-8 file prefix.",
                Map.of("host", HOST, "path", PATH, "maxBytes", limit(65536, 1048576)), required));
        tools.add(new Tool("tail_log", "Return the latest lines of a log.",
                Map.of("host", HOST, "path", PATH, "lines", limit(100, 1000)), required));
        tools.add(new Tool("search_logs", "Filter recent log lines by literal text and optional local timestamps.",
                Map.of("host", HOST, "path", PATH, "keyword", text("Literal keyword."), "lines", limit(100, 1000),
                        "from", text("yyyy-MM-dd HH:mm:ss"), "to", text("yyyy-MM-dd HH:mm:ss")),
                List.of("host", "path", "keyword")));
        tools.add(new Tool("list_backups", "List authorized backup tasks, optionally for one server.",
                Map.of("host", HOST), List.of()));
        tools.add(new Tool("compare_backup", "Compare a backup to the current remote files.",
                Map.of("backupTaskId", BACKUP), List.of("backupTaskId")));
        tools.add(new Tool("create_backup", "Request approval to back up existing files.",
                Map.of("host", HOST, "files", strings("Absolute remote paths.", 16)), List.of("host", "files")));
        var rollback = new LinkedHashMap<String, Map<String, ?>>();
        rollback.put("backupTaskId", BACKUP);
        rollback.put("files", strings("Exact source paths from this backup. Omit to restore the entire task.", 500));
        if (client.permissions().contains("get_task_status")) rollback.put("async", BACKGROUND);
        tools.add(new Tool("rollback", "Request desktop approval to restore a task. Newly created files are deleted.",
                rollback, List.of("backupTaskId")));
        tools.add(new Tool("check_connection", "Test a configured connection.", Map.of("host", HOST), List.of("host")));
        tools.add(new Tool("get_server_status", "Read Linux server metrics via SSH.", Map.of("host", HOST), List.of("host")));
        tools.add(new Tool("list_deploy_templates", "Show available desktop presets and capabilities.", Map.of(), List.of()));
        var template = Map.<String, Map<String, ?>>of("template", TEMPLATE);
        tools.add(new Tool("health_check", "Check the preset HTTP endpoint.", template, List.of("template")));
        tools.add(new Tool("get_service_status", "Query a preset systemd unit.", template, List.of("template")));
        tools.add(new Tool("restart_service", "Request approval to restart a preset systemd unit.", template, List.of("template")));
        var presetFiles = Map.<String, Map<String, ?>>of("template", TEMPLATE, "fileIds", FILES, "dryRun", PREVIEW);
        tools.add(new Tool("deploy_template", "Deploy to a preset destination.", presetFiles, List.of("template", "fileIds")));
        tools.add(new Tool("hot_reload", "Deploy class files and invoke the preset reload script.",
                presetFiles, List.of("template", "fileIds")));
        if (!client.repositories().isEmpty()) {
            tools.add(new Tool("deploy_changes", "Prepare and deploy a committed change set.",
                    Map.of("repository", REPO, "commit", COMMIT, "host", HOST, "remoteDir", PATH, "dryRun", PREVIEW),
                    List.of("repository", "commit", "host", "remoteDir")));
        }
        boolean paths = local && client.localRoot() != null && !client.localRoot().isBlank();
        for (String name : List.of("deploy_files", "compare_files", "deploy_batch")) {
            var props = new LinkedHashMap<String, Map<String, ?>>();
            boolean batch = name.equals("deploy_batch");
            String target = batch ? "hosts" : "host";
            props.put(target, batch ? array("Authorized numeric server IDs.", "integer", 16) : HOST);
            props.put("remoteDir", PATH);
            if (!name.equals("compare_files")) props.put("dryRun", PREVIEW);
            if (name.equals("deploy_files") && client.permissions().contains("get_task_status")) props.put("async", BACKGROUND);
            props.put("fileIds", FILES);
            if (paths) props.put("localFiles", strings("Absolute paths under your local root.", 16));
            String description = switch (name) {
                case "deploy_batch" -> "Deploy the same files to multiple hosts with individual approvals.";
                case "compare_files" -> "Compare staged files with their remote counterparts by content.";
                default -> "Preview by default. Set dryRun=false for desktop approval, backup and deployment.";
            };
            tools.add(new Tool(name, description, props, paths ? List.of(target, "remoteDir")
                    : List.of(target, "remoteDir", "fileIds")));
        }
    }

    private static Map<String, ?> text(String description) {
        return Map.of("type", "string", "description", description, "minLength", 1, "maxLength", 4096);
    }

    private static Map<String, ?> limit(int defaultValue, int maximum) {
        return Map.of("type", "integer", "minimum", 1, "maximum", maximum, "default", defaultValue);
    }

    private static Map<String, ?> strings(String description, int maximum) {
        return array(description, "string", maximum);
    }

    private static Map<String, ?> array(String description, String type, int maximum) {
        return Map.of("type", "array", "items", Map.of("type", type), "minItems", 1,
                "maxItems", maximum, "uniqueItems", true, "description", description);
    }
}
