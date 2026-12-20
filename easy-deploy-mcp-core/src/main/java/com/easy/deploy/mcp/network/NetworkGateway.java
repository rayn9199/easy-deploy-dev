package com.easy.deploy.mcp.network;

import com.easy.deploy.core.deploy.bean.EasyBackupFile;
import com.easy.deploy.core.deploy.bean.EasyBackupTask;
import com.easy.deploy.core.deploy.sync.EasySyncDeployResult;
import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.easy.deploy.core.ssh.EasySshClient;
import com.easy.deploy.mcp.network.McpApi.*;
import com.easy.deploy.mcp.security.EasyMcpSecurityGuard;
import com.easy.deploy.mcp.service.EasyMcpHostService;
import com.easy.deploy.mcp.tool.EasyBackupTool;
import com.easy.deploy.mcp.tool.EasyDeployTool;
import com.easy.deploy.mcp.tool.EasyRemoteReadTool;

import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/** Network policy boundary. Never invoke a tool by reflection or re-resolve a checked host by name. */
public final class NetworkGateway implements Gateway, AutoCloseable {
    final Access access;
    final Approver approver;
    final boolean local;
    final McpFiles files;
    final EasyMcpHostService hosts;
    final EasyRemoteReadTool reads;
    final EasyDeployTool deploys;
    final EasyBackupTool backups;
    final EasyMcpSecurityGuard guard;
    final WorkflowTasks tasks;
    final RepositoryTools repositories;
    final OperationTools operations;
    final ReleaseTools releases;
    private volatile boolean closed;

    public WorkflowTasks tasks() { return tasks; }

    public NetworkGateway(Access access, Approver approver, boolean local, Path dataDir,
                          EasyMcpHostService hosts, EasyRemoteReadTool reads, EasyDeployTool deploys,
                          EasyBackupTool backups, EasyMcpSecurityGuard guard) {
        this.access = access;
        this.approver = approver;
        this.local = local;
        this.tasks = new WorkflowTasks(access, dataDir);
        this.files = new McpFiles(dataDir);
        this.hosts = hosts;
        this.reads = reads;
        this.deploys = deploys;
        this.backups = backups;
        this.guard = guard;
        this.repositories = new RepositoryTools(this);
        this.operations = new OperationTools(this);
        this.releases = new ReleaseTools(this, repositories);
    }

    @Override public void close() {
        closed = true;
        try { tasks.close(); } finally { files.close(); }
    }

    void active(Client client) {
        WorkflowTasks.checkpoint();
        if (closed || client == null || !access.active(client) || Thread.currentThread().isInterrupted()) {
            throw new SecurityException("Client inactive");
        }
    }

    @Override public List<Map<String, Object>> tools(Client client) {
        active(client);
        return NetworkTools.allowed(client, local).stream().map(NetworkTools.Tool::schema).toList();
    }

    NetworkTools.Tool require(Client client, String name) {
        active(client);
        return NetworkTools.allowed(client, local).stream().filter(t -> t.name().equals(name)).findFirst()
                .orElseThrow(() -> new SecurityException("Tool unavailable"));
    }

    @Override public Map<String, Object> upload(Client client, String filename, InputStream body) throws Exception {
        active(client);
        if (NetworkTools.allowed(client, local).stream().noneMatch(t -> t.properties().containsKey("fileIds"))) {
            throw new SecurityException("File upload unavailable");
        }
        return files.upload(client, filename, body);
    }

    @Override public Object call(Client client, String name, Map<String, Object> args) throws Exception {
        NetworkTools.Tool tool = require(client, name);
        if (!tool.valid(args)) return error("Check the argument names, types and limits in tools/list");
        java.util.concurrent.Callable<Object> run = () -> {
            active(client);
            try {
                return EasySshClient.withKnownHostsOnly(() -> execute(client, name, args));
            } catch (InvalidInput e) {
                return error(e.getMessage());
            }
        };
        if (NetworkTools.ASYNC.contains(name) || Boolean.TRUE.equals(args.get("async"))) {
            require(client, "get_task_status");
            return tasks.submit(client, name, args, run);
        }
        if (name.equals("deploy_files") || name.equals("rollback")) {
            return tasks.track(client, name, args, run);
        }
        return run.call();
    }

    boolean authorized(Client client, HostServerConfig host) {
        return client.hostIds().contains(host.getId()) && (client.environments().isEmpty()
                || host.getEnv() != null && client.environments().contains(host.getEnv()));
    }

    List<Profile> profiles(Client client) {
        active(client);
        return access.profiles().stream().filter(p -> {
            try {
                var target = host(client, p.hostId());
                if (!p.remoteDir().isBlank()) scoped(client, target, p.remoteDir(), false);
                return true;
            } catch (SecurityException denied) {
                return false;
            }
        }).toList();
    }

    Profile profile(Client client, String name) {
        return profiles(client).stream().filter(p -> p.name().equals(name)).findFirst()
                .orElseThrow(() -> new SecurityException("Template unavailable"));
    }

    Object execute(Client client, String name, Map<String, Object> args) throws Exception {
        return switch (name) {
            case "list_repositories", "list_commits", "get_commit_changes", "compile_files" ->
                    repositories.call(client, name, args);
            case "compare_files", "deploy_batch", "deploy_changes", "deploy_template", "hot_reload" ->
                    releases.call(client, name, args);
            case "check_connection", "get_server_status", "search_logs", "health_check", "get_service_status",
                    "restart_service", "create_backup", "compare_backup" -> operations.call(client, name, args);
            case "get_task_status", "get_task_logs", "cancel_task", "generate_deploy_report", "list_deployments" ->
                    tasks.call(client, name, args);
            case "list_deploy_templates" -> Map.of("success", true, "templates", profiles(client).stream()
                    .map(p -> Map.of("name", p.name(), "hostId", p.hostId(), "remoteDir", p.remoteDir(),
                            "healthCheck", !p.healthUrl().isBlank(), "service", !p.service().isBlank(),
                            "hotReload", !p.hotReload().isBlank())).toList());
            case "list_servers" -> {
                var servers = hosts.findAll().stream().filter(h -> authorized(client, h))
                        .map(h -> server(h, client)).toList();
                yield Map.of("success", true, "servers", servers, "total", servers.size());
            }
            case "list_backups" -> {
                int id = args.containsKey("host") ? host(client, args.get("host")).getId() : -1;
                var tasks = visible(client).stream().filter(t -> id == -1 || t.host.getId() == id)
                        .map(Task::summary).toList();
                yield Map.of("success", true, "backups", tasks, "total", tasks.size());
            }
            case "rollback" -> rollback(client, args);
            case "deploy_files" -> deploy(client, host(client, args.get("host")), args);
            case "list_remote_dir", "read_remote_file", "tail_log" -> {
                HostServerConfig host = host(client, args.get("host"));
                String path = scoped(client, host, string(args.get("path")), false);
                var result = switch (name) {
                    case "list_remote_dir" -> reads.listRemoteDir(host, path, true);
                    case "read_remote_file" -> reads.readRemoteFile(host, path, limit(args.get("maxBytes"), 1048576), true);
                    default -> reads.tailLog(host, path, limit(args.get("lines"), 1000), true);
                };
                yield Boolean.TRUE.equals(result.get("success")) ? result : error("Remote read failed");
            }
            default -> throw new SecurityException("Tool unavailable");
        };
    }

    Map<String, Object> server(HostServerConfig host, Client client) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", host.getId());
        item.put("displayName", host.getDisplayName());
        item.put("ip", host.getIp());
        item.put("port", host.getPort());
        item.put("env", host.getEnv());
        item.put("remoteRoot", client.remoteRoot());
        return item;
    }

    HostServerConfig host(Client client, Object key) {
        boolean byId = key instanceof Integer || key instanceof Long;
        String value = byId ? key.toString() : string(key);
        var matches = hosts.findAll().stream().filter(h -> authorized(client, h))
                .filter(h -> byId ? value.equals(String.valueOf(h.getId()))
                        : value.equalsIgnoreCase(h.getDisplayName()) || value.equals(h.getIp())
                        || value.equals(h.getIp() + ":" + h.getPort())
                        || value.equals(h.getIp() + ":" + h.getPort() + ":" + h.getUsername())).toList();
        if (matches.size() != 1) throw new SecurityException("Server unavailable or ambiguous. Use its numeric ID");
        return matches.getFirst();
    }

    // Literal POSIX paths only. JSch interprets wildcards and backslash quoting even without a shell.
    String literal(String path) {
        // A dollar sign is allowed only in a nested Java class leaf.
        if (path == null || path.length() > 2048 || !McpApi.literalPath(path.replace('$', '_'))
                || path.contains("$") && !path.matches("[^$]*/[\\p{L}\\p{N}_]+(?:\\$[\\p{L}\\p{N}_]+)+\\.class")) {
            throw new SecurityException("Unsafe remote path");
        }
        return guard.normalizeRemotePath(path);
    }

    String scoped(Client client, HostServerConfig host, String path, boolean write) {
        String root = literal(client.remoteRoot());
        String value = literal(path);
        if (root.equals("/") || !(value.equals(root) || value.startsWith(root + "/"))) {
            throw new SecurityException("Remote path outside allowed directory");
        }
        // Keep the backup repository isolated even if it is nested in the deployment tree.
        if (host.getBackupDir() != null && !host.getBackupDir().isBlank()) {
            String backup = literal(host.getBackupDir());
            if (backup.equals("/") || value.equals(backup) || value.startsWith(backup + "/")) {
                throw new SecurityException("Reserved backup directory");
            }
        }
        return write ? guard.checkWritePathAllowed(value) : value;
    }

    record Target(int id, String env, String name, String ip, String port, String user, String channel,
                          String jump, String jumpPort, String jumpUser, String relay, String agent, String backup) {
        Target(HostServerConfig h) {
            this(h.getId(), h.getEnv(), h.getDisplayName(), h.getIp(), h.getPort(), h.getUsername(), h.getChannelType(),
                    h.getJumpHost(), h.getJumpPort(), h.getJumpUsername(), h.getAgentRelayUrl(), h.getAgentId(),
                    h.getBackupDir());
        }
    }

    void approve(Client client, String operation, HostServerConfig host, String details) {
        active(client);
        Target target = new Target(host);
        String label = "[" + Objects.toString(host.getEnv(), "-") + "] #" + host.getId() + " " + hosts.describe(host) + " / " + host.getUsername()
                + (host.isAgentChannel() ? " / Agent " + host.getAgentId() : "");
        approveClient(client, operation, label, details);
        if (!target.equals(new Target(host(client, target.id()))) || !target.equals(new Target(host))) {
            throw new SecurityException("Server changed during approval");
        }
    }

    void approveClient(Client client, String operation, String target, String details) {
        active(client);
        long start = System.nanoTime();
        boolean ok;
        tasks.waiting(true);
        try {
            ok = approver.approve(new Approval(client.name() + " [" + client.id() + "]", operation, target, details));
        } finally {
            tasks.waiting(false);
        }
        access.audit(client.id(), operation + ".approval", ok ? "approved" : "denied",
                (System.nanoTime() - start) / 1_000_000);
        active(client);
        if (!ok) throw new SecurityException("Desktop approval declined or timed out");
    }

    Object deploy(Client client, HostServerConfig host, Map<String, Object> args) throws Exception {
        if (args.containsKey("localFiles") == args.containsKey("fileIds")
                || !(args.getOrDefault("dryRun", true) instanceof Boolean dryRun)) {
            throw new InvalidInput("Specify one file source and a boolean dryRun");
        }
        String dir = scoped(client, host, string(args.get("remoteDir")), true);
        List<String> localFiles = strings(args.get("localFiles"), 16);
        List<String> fileIds = strings(args.get("fileIds"), 16);
        try (var snapshot = files.snapshot(client, localFiles, fileIds, local)) {
            for (String file : snapshot.paths()) {
                scoped(client, host, dir + "/" + Path.of(file).getFileName(), true);
            }
            if (!dryRun) {
                guard.checkWritePathAllowed(literal(host.getBackupDir()));
                approve(client, "deploy_files", host, dir + "\n" + snapshot.summary());
                snapshot.verify();
            }
            active(client);
            var result = deployment(deploys.deployScoped(host, snapshot.paths(), dir, dryRun));
            result.put("hostId", host.getId());
            return result;
        }
    }

    // Keep staging paths, backup locations and raw backend exceptions off the wire.
    Map<String, Object> deployment(EasySyncDeployResult result) {
        Map<String, Object> output = new LinkedHashMap<>();
        output.put("success", result.isSuccess());
        output.put("dryRun", result.isDryRun());
        output.put("remoteDir", result.getRemoteDir());
        output.put("backupTaskId", result.getBackupTaskId());
        output.put("files", result.getFiles().stream().map(file -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("remotePath", file.getRemotePath());
            item.put("size", file.getSize());
            item.put("precheckOk", file.isPrecheckOk());
            item.put("uploaded", file.getUploaded());
            item.put("remoteSize", file.getRemoteSize());
            return item;
        }).toList());
        return output;
    }

    record Entry(String path, String backupPath, boolean isNew) {
        EasyBackupFile file() {
            EasyBackupFile file = new EasyBackupFile(path, backupPath);
            file.setNew(isNew);
            return file;
        }
    }

    record Task(String id, String time, HostServerConfig host, List<Entry> entries) {
        Map<String, Object> summary() {
            return Map.of("taskId", id, "backupTime", Objects.toString(time, ""), "hostId", host.getId(),
                    "files", entries.stream().map(e -> Map.of("sourcePath", e.path, "isNew", e.isNew)).toList());
        }
    }

    List<Task> visible(Client client) {
        List<HostServerConfig> all = hosts.findAll();
        List<Task> result = new ArrayList<>();
        for (EasyBackupTask task : backups.tasks()) {
            // Legacy ledger stores endpoint triples, not host IDs. Match against ALL servers
            // before checking access, otherwise aliases can cross authorization boundaries.
            HostServerConfig owner = task.getHostInfo();
            if (owner == null || owner.getIp() == null || owner.getPort() == null || owner.getUsername() == null
                    || task.getBackupFileList() == null || task.getBackupFileList().isEmpty()) continue;
            var matches = all.stream().filter(owner::equals).toList();
            if (matches.size() != 1 || !authorized(client, matches.getFirst())) continue;
            HostServerConfig host = matches.getFirst();
            try {
                String repository = literal(host.getBackupDir());
                List<Entry> entries = new ArrayList<>();
                for (EasyBackupFile file : task.getBackupFileList()) {
                    String source = scoped(client, host, file.getSourcePath(), false);
                    String copy = literal(file.getBackupPath());
                    if (!source.equals(file.getSourcePath()) || !copy.equals(file.getBackupPath())
                            || !copy.startsWith(repository + "/")) {
                        throw new SecurityException("Invalid backup entry");
                    }
                    entries.add(new Entry(source, copy, file.isNew()));
                }
                result.add(new Task(task.getTaskId(), task.getBackupTime(), host, entries));
            } catch (SecurityException ignored) {
                // Never expose part of a mixed-scope task.
            }
        }
        return result;
    }

    Task task(Client client, String id) {
        return visible(client).stream().filter(t -> id.equals(t.id)).findFirst()
                .orElseThrow(() -> new SecurityException("Backup unavailable"));
    }

    Object rollback(Client client, Map<String, Object> args) {
        Task task = task(client, string(args.get("backupTaskId")));
        List<String> filter = strings(args.get("files"), 500);
        List<Entry> selected = task.entries.stream().filter(e -> filter.isEmpty() || filter.contains(e.path)).toList();
        if (selected.isEmpty() || (!filter.isEmpty() && selected.size() != filter.size())
                || selected.stream().map(Entry::path).distinct().count() != selected.size()) {
            throw new InvalidInput("Use exact, unique source paths from this task");
        }
        for (Entry entry : selected) scoped(client, task.host, entry.path, true);
        String details = "Backup #" + task.id + "\n" + selected.stream()
                .map(e -> (e.isNew ? "DELETE " : "RESTORE ") + e.path).collect(Collectors.joining("\n"));
        approve(client, "rollback", task.host, details);
        Task current = task(client, task.id);
        if (current.host.getId() != task.host.getId() || !task.equals(current)) {
            throw new SecurityException("Backup changed during approval");
        }
        active(client);
        var result = backups.rollbackScoped(task.host, selected.stream().map(Entry::file).toList());
        return Map.of("success", result.isSuccess(), "backupTaskId", task.id, "hostId", task.host.getId(),
                "restoredFiles", result.getSuccessFiles(), "failedFiles", result.getFailedFiles());
    }

    static class InvalidInput extends IllegalArgumentException {
        InvalidInput(String message) { super(message); }
    }

    static Map<String, Object> error(String message) {
        return Map.of("success", false, "error", message);
    }

    static String string(Object value) {
        if (value instanceof String s && !s.isBlank()) return s;
        throw new InvalidInput("Expected a non-empty string");
    }

    static List<String> strings(Object value, int max) {
        if (value == null) return List.of();
        if (value instanceof List<?> list && !list.isEmpty() && list.size() <= max) {
            var values = list.stream().map(NetworkGateway::string).toList();
            if (new HashSet<>(values).size() == values.size()) return values;
        }
        throw new InvalidInput("Expected a non-empty array of distinct strings within the file limit");
    }

    static Integer limit(Object value, int max) {
        if (value == null) return null;
        if ((value instanceof Integer || value instanceof Long) && ((Number) value).longValue() >= 1
                && ((Number) value).longValue() <= max) return ((Number) value).intValue();
        throw new InvalidInput("Expected an integer within the allowed range");
    }
}
