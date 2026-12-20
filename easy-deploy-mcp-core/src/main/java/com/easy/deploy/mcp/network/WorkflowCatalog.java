package com.easy.deploy.mcp.network;

import com.easy.deploy.core.reader.manager.db.RepoDAO;
import com.easy.deploy.mcp.network.McpApi.Role;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Role ceilings shared by the desktop grant editor, persistence and the HTTP gateway. */
public final class WorkflowCatalog {
    private WorkflowCatalog() {}

    private static final Set<String> ORIGINAL = Set.of("list_servers", "list_remote_dir", "read_remote_file",
            "tail_log", "list_backups", "deploy_files", "rollback");

    public static boolean requiresTaskStatus(String permission) {
        return NetworkTools.ASYNC.contains(permission);
    }

    public static Set<String> legacy(Role role) {
        var result = new LinkedHashSet<>(permissions(role));
        result.retainAll(ORIGINAL);
        return Collections.unmodifiableSet(result);
    }

    public static Set<String> permissions(Role role) {
        var result = new LinkedHashSet<>(List.of("list_servers", "list_remote_dir", "read_remote_file",
                "tail_log", "list_backups", "list_repositories", "list_commits", "get_commit_changes",
                "check_connection", "get_server_status", "search_logs", "health_check", "get_service_status",
                "compare_backup", "list_deploy_templates", "list_deployments", "generate_deploy_report",
                "get_task_status", "get_task_logs"));
        if (role == Role.DEVELOPER || role == Role.OPERATOR) {
            result.addAll(List.of("compile_files", "compare_files", "deploy_files", "deploy_changes",
                    "deploy_batch", "deploy_template", "hot_reload", "cancel_task"));
        }
        if (role == Role.OPERATOR) result.addAll(List.of("rollback", "create_backup", "restart_service"));
        return Collections.unmodifiableSet(result);
    }

    /** Ignore missing checkouts and linked git directories. No repository credentials leave the desktop. */
    @SuppressWarnings("deprecation")
    public static List<String> repositories() {
        var roots = new java.util.TreeSet<String>();
        for (var entry : RepoDAO.getInstance().findAll().values()) {
            var config = entry.getRepositoryConfig();
            if (config == null || config.getLocalRepoRoot() == null || config.getLocalRepoRoot().isBlank()) continue;
            try {
                Path path = Path.of(config.getLocalRepoRoot()).toRealPath();
                if (path.getParent() != null && Files.isDirectory(path.resolve(".git"), LinkOption.NOFOLLOW_LINKS)) {
                    roots.add(path.toString());
                }
            } catch (IOException | java.nio.file.InvalidPathException ignored) {
                // Offline checkouts are unavailable for new authorizations.
            }
        }
        return List.copyOf(roots);
    }
}
