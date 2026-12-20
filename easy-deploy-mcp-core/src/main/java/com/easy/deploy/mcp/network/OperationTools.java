package com.easy.deploy.mcp.network;

import com.easy.deploy.core.deploy.channel.RemoteOperations;
import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.easy.deploy.mcp.network.McpApi.Client;
import com.easy.deploy.mcp.network.McpApi.Profile;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static com.easy.deploy.core.ssh.EasySshClient.escapeShellArg;
import static com.easy.deploy.mcp.network.NetworkGateway.*;

/** Desktop-only operations. Clients can select a resource, never a command or a health URL. */
final class OperationTools {
    private final NetworkGateway g;

    OperationTools(NetworkGateway gateway) {
        this.g = gateway;
    }

    Object call(Client client, String name, Map<String, Object> args) throws Exception {
        return switch (name) {
            case "check_connection" -> connection(g.host(client, args.get("host")));
            case "get_server_status" -> status(g.host(client, args.get("host")));
            case "search_logs" -> search(client, args);
            case "health_check" -> health(g.profile(client, string(args.get("template"))));
            case "get_service_status", "restart_service" -> service(client,
                    g.profile(client, string(args.get("template"))), name.equals("restart_service"));
            case "create_backup" -> backup(client, g.host(client, args.get("host")), strings(args.get("files"), 16));
            case "compare_backup" -> compare(client, g.task(client, string(args.get("backupTaskId"))));
            default -> throw new SecurityException("Tool unavailable");
        };
    }

    private Object connection(HostServerConfig host) {
        long start = System.nanoTime();
        var sessions = g.reads.sessions();
        boolean connected;
        try {
            if (host.isAgentChannel()) {
                connected = sessions.testAgentChannel(host) == null;
            } else {
                try (var session = sessions.open(host); var channel = session.newChannel()) {
                    connected = true;
                }
            }
        } catch (RuntimeException e) {
            connected = false;
        }
        return Map.of("success", connected, "hostId", host.getId(), "connected", connected,
                "channel", host.isAgentChannel() ? "agent" : "sftp", "durationMs", elapsed(start));
    }

    private static long elapsed(long start) {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
    }

    // Return only numeric metrics, never raw command output, mount names or process arguments.
    private static final String METRICS = """
            export LC_ALL=C
            awk '{print int($1)}' /proc/uptime
            awk '{print $1}' /proc/loadavg
            awk '/^MemTotal:/{print $2} /^MemAvailable:/{print $2}' /proc/meminfo
            df -Pk / | awk 'NR==2 {print $2; print $4}'
            (head -1 /proc/stat; sleep 0.25; head -1 /proc/stat) | awk '
            {t=0; for(i=2;i<=9;i++) t+=$i; idle=$5+$6}
            NR==1 {a=t; b=idle}
            NR==2 && t>a {print int(100*(1-(idle-b)/(t-a)))}'
            """;

    private Object status(HostServerConfig host) {
        if (host.isAgentChannel()) return error("Server metrics require Linux over SSH");
        try (var session = g.reads.sessions().open(host)) {
            var result = session.exec(METRICS, 10_000);
            var values = result.getStdout().lines().toList();
            if (result.getExitCode() != 0 || values.size() != 7) return error("Linux metrics unavailable");
            double load = Double.parseDouble(values.get(1));
            if (!Double.isFinite(load)) return error("Invalid load average");
            return Map.of("success", true, "hostId", host.getId(), "uptimeSeconds", Long.parseLong(values.get(0)),
                    "loadAverage1m", load, "memoryTotalKiB", Long.parseLong(values.get(2)),
                    "memoryAvailableKiB", Long.parseLong(values.get(3)), "rootDiskTotalKiB", Long.parseLong(values.get(4)),
                    "rootDiskAvailableKiB", Long.parseLong(values.get(5)), "cpuPercent", Integer.parseInt(values.get(6)));
        } catch (NumberFormatException e) {
            return error("Invalid Linux metrics");
        }
    }

    private Object health(Profile profile) throws InterruptedException {
        if (profile.healthUrl().isBlank()) return error("Configure a health URL in the desktop template");
        URI uri = URI.create(profile.healthUrl());
        if (!Set.of("http", "https").contains(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null) {
            return error("Invalid health URL");
        }
        long start = System.nanoTime();
        Duration timeout = Duration.ofSeconds(5);
        try (var http = HttpClient.newBuilder().connectTimeout(timeout).followRedirects(HttpClient.Redirect.NEVER).build()) {
            var request = HttpRequest.newBuilder(uri).timeout(timeout).GET().build();
            var response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
            try (var ignored = response.body()) {
                int code = response.statusCode();
                return Map.of("success", code >= 200 && code < 300, "statusCode", code, "durationMs", elapsed(start));
            }
        } catch (IOException e) {
            return error("Health endpoint unavailable");
        }
    }

    private Object service(Client client, Profile profile, boolean restart) {
        var host = g.host(client, profile.hostId());
        if (host.isAgentChannel()) return error("Service management requires systemd over SSH");
        String unit = profile.service();
        if (!unit.matches("[a-zA-Z0-9_][a-zA-Z0-9_.@-]{0,245}")) {
            return error("Configure a systemd service in the desktop template");
        }
        if (!unit.endsWith(".service")) unit += ".service";
        if (restart) {
            g.approve(client, "restart_service", host, "Restart systemd service\n" + unit);
            if (!profile.equals(g.profile(client, profile.name()))) throw new SecurityException("Template changed");
            WorkflowTasks.checkpoint();
        }
        String systemctl = "systemctl --no-ask-password --no-pager ";
        try (var session = g.reads.sessions().open(host)) {
            g.active(client);
            if (restart && session.exec(systemctl + "restart -- " + escapeShellArg(unit), 60_000).getExitCode() != 0) {
                return error("Service restart failed or timed out");
            }
            var response = session.exec(systemctl + "is-active -- " + escapeShellArg(unit), 10_000);
            String state = response.getStdout().strip();
            if (!Set.of("active", "activating", "reloading", "inactive", "deactivating", "failed",
                    "maintenance", "refreshing").contains(state)) return error("Service state unavailable");
            boolean active = response.getExitCode() == 0 && state.equals("active");
            return Map.of("success", !restart || active, "hostId", host.getId(), "service", unit,
                    "state", state, "active", active);
        }
    }

    private Object search(Client client, Map<String, Object> args) {
        var host = g.host(client, args.get("host"));
        String path = g.scoped(client, host, string(args.get("path")), false);
        String keyword = string(args.get("keyword"));
        if (keyword.length() > 256) return error("Use at most 256 characters for the keyword");
        int lines = g.guard.capLines(limit(args.get("lines"), 1000));
        LocalDateTime from, to;
        try {
            from = args.containsKey("from") ? timestamp(string(args.get("from"))) : null;
            to = args.containsKey("to") ? timestamp(string(args.get("to"))) : null;
        } catch (DateTimeParseException e) {
            return error("Use local log timestamps such as 2026-01-31 13:45:00");
        }
        if (from != null && to != null && to.isBefore(from)) return error("from must not exceed to");

        // Cap bytes at the source even if the log has no line breaks. Match locally, without grep or regex input.
        int bytes = g.guard.capMaxBytes(1 << 20);
        try (var session = g.reads.sessions().open(host); var ops = session.newChannel()) {
            if (!ops.verifyPath(path, false)) return error("Log file unavailable");
            var tail = session.exec("tail -c " + (bytes + 1) + " " + escapeShellArg(path), 30_000);
            if (tail.getExitCode() != 0) return error("Log read failed");
            String text = tail.getStdout();
            boolean truncated = tail.getStdoutBytes().length > bytes;
            int first = truncated ? text.indexOf('\n') + 1 : 0;
            if (truncated && first == 0) return error("Log line exceeds search window");
            int start = text.length();
            for (int i = 0; i < lines && start > first; i++) {
                start = Math.max(first, text.lastIndexOf('\n', start - 2) + 1);
            }
            List<String> matches = new ArrayList<>();
            int remaining = 65_536;
            for (String line : text.substring(start).lines().toList()) {
                if (!line.contains(keyword)) continue;
                if (from != null || to != null) {
                    if (line.length() < 19) continue;
                    try {
                        var time = timestamp(line.substring(0, 19));
                        if ((from != null && time.isBefore(from)) || (to != null && time.isAfter(to))) continue;
                    } catch (DateTimeParseException ignored) {
                        continue;
                    }
                }
                if (line.length() > remaining) {
                    truncated = true;
                    break;
                }
                matches.add(line);
                remaining -= line.length();
            }
            return Map.of("success", true, "matches", matches, "count", matches.size(), "truncated", truncated || start > 0);
        }
    }

    private static LocalDateTime timestamp(String value) {
        return LocalDateTime.parse(value.replace(' ', 'T'));
    }

    private Object backup(Client client, HostServerConfig host, List<String> files) {
        String repository = g.guard.checkWritePathAllowed(g.literal(host.getBackupDir()));
        if (files.isEmpty() || files.stream().anyMatch(path -> !path.equals(g.scoped(client, host, path, true)))) {
            return error("Use exact file paths");
        }
        if (g.hosts.findAll().stream().filter(host::equals).count() != 1) {
            return error("Backup ledger requires a unique host endpoint");
        }
        String root = repository + "/mcp/" + UUID.randomUUID();
        String base = host.getBaseDir();
        int offset = base != null && files.stream().allMatch(path -> path.startsWith(base + "/")) ? base.length() : 0;
        var destinations = files.stream().map(path -> g.literal(root + path.substring(offset))).toList();
        g.approve(client, "create_backup", host, "Back up files\n" + String.join("\n", files));
        try (var session = g.reads.sessions().open(host); var ops = session.newChannel()) {
            for (int i = 0; i < files.size(); i++) {
                WorkflowTasks.checkpoint();
                if (!ops.verifyPath(files.get(i), false) || ops.verifyPath(destinations.get(i), false)) {
                    return error("Source unavailable or backup already exists");
                }
            }
            g.active(client);
            String id = g.backups.createScopedTask(host);
            if (id == null) return error("Cannot create backup ledger entry");
            for (int i = 0; i < files.size(); i++) {
                WorkflowTasks.checkpoint();
                g.active(client);
                String path = files.get(i), copy = destinations.get(i);
                ops.mkdirs(copy.substring(0, copy.lastIndexOf('/')));
                if (!ops.verifyPath(path, false) || ops.verifyPath(copy, false)
                        || session.exec("cp -p " + escapeShellArg(path) + " " + escapeShellArg(copy), 60_000).getExitCode() != 0) {
                    return Map.of("success", false, "backupTaskId", id, "fileCount", i, "error", "Backup incomplete");
                }
                g.backups.recordScopedCopy(id, path, copy);
                WorkflowTasks.progress(10 + 85 * (i + 1) / files.size(), "Backed up file " + (i + 1) + " of " + files.size());
            }
            return Map.of("success", true, "backupTaskId", id, "fileCount", files.size());
        }
    }

    private Object compare(Client client, Task task) {
        if (task.entries().size() > 500) return error("Backup exceeds the comparison limit");
        List<Map<String, String>> files = new ArrayList<>();
        boolean available = true;
        try (var session = g.reads.sessions().open(task.host()); var ops = session.newChannel()) {
            for (var entry : task.entries()) {
                g.active(client);
                boolean current = ops.verifyPath(entry.path(), false);
                String state;
                if (entry.isNew()) state = current ? "added" : "unchanged";
                else if (!ops.verifyPath(entry.backupPath(), false)) {
                    state = "backup_missing";
                    available = false;
                } else if (!current) state = "deleted";
                else {
                    boolean agent = task.host().isAgentChannel();
                    state = checksum(ops, entry.path(), agent).equals(checksum(ops, entry.backupPath(), agent))
                            ? "unchanged" : "modified";
                }
                files.add(Map.of("sourcePath", entry.path(), "status", state));
            }
        }
        return Map.of("success", available, "backupTaskId", task.id(), "files", files);
    }

    // Relay agents allow md5sum for change detection. Never return hashes or backup locations.
    private String checksum(RemoteOperations ops, String path, boolean agent) {
        var result = ops.exec((agent ? "md5sum " : "sha256sum ") + escapeShellArg(path), 30_000);
        String hash = result.getStdout().strip().split("\\s+", 2)[0];
        if (result.getExitCode() != 0 || !hash.matches(agent ? "[0-9a-f]{32}" : "[0-9a-f]{64}")) {
            throw new IllegalStateException("Checksum unavailable");
        }
        return hash;
    }
}
