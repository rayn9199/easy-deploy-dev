package com.easy.deploy.mcp.network;

import com.easy.deploy.core.deploy.channel.RemoteOperations;
import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.easy.deploy.core.ssh.EasySshClient;
import com.easy.deploy.mcp.network.McpApi.Client;
import com.easy.deploy.mcp.network.McpApi.Profile;
import com.easy.deploy.mcp.network.McpFiles.FileCopy;
import com.easy.deploy.mcp.network.McpFiles.Snapshot;
import com.easy.deploy.mcp.network.NetworkGateway.Target;

import java.io.DataInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import static com.easy.deploy.mcp.network.NetworkGateway.string;
import static com.easy.deploy.mcp.network.NetworkGateway.strings;

/** All release paths lead to the same checked, backup-first deployment as deploy_files. */
final class ReleaseTools {
    private final NetworkGateway g;

    private final RepositoryTools repositories;

    ReleaseTools(NetworkGateway gateway, RepositoryTools repositories) {
        g = gateway;
        this.repositories = repositories;
    }

    private record File(String remote, FileCopy copy) {
        String directory() { return remote.substring(0, remote.lastIndexOf('/')); }

        boolean matches(RemoteOperations ops, long remoteSize) throws IOException {
            if (copy.size() != remoteSize) return false;
            try (var stream = ops.read(remote)) {
                return copy.matches(stream);
            }
        }
    }

    private record Destination(HostServerConfig host, Target target) {
        Destination(HostServerConfig host) { this(host, new Target(host)); }
    }

    Object call(Client client, String name, Map<String, Object> args) throws Exception {
        if (!(args.getOrDefault("dryRun", true) instanceof Boolean dryRun)) {
            return Map.of("success", false, "error", "Expected a boolean dryRun");
        }
        Profile profile = switch (name) {
            case "deploy_template", "hot_reload" -> g.profile(client, string(args.get("template")));
            default -> null;
        };
        var destinations = name.equals("deploy_batch") ? batch(client, args.get("hosts")) :
                List.of(new Destination(g.host(client, profile == null ? args.get("host") : profile.hostId())));
        if (profile != null && profile.remoteDir().isBlank()) {
            return NetworkGateway.error("Configure a deployment directory in the desktop template");
        }
        String dir = profile == null ? string(args.get("remoteDir")) : string(profile.remoteDir());
        for (var destination : destinations) {
            dir = g.scoped(client, destination.host(), dir, !name.equals("compare_files"));
        }
        if (name.equals("deploy_changes")) {
            String repo = string(args.get("repository"));
            String commit = string(args.get("commit"));
            var artifacts = repositories.artifacts(client, repo, commit);
            try (var snapshot = g.files.snapshotArtifacts(client, List.copyOf(artifacts.values()))) {
                var files = paths(dir, snapshot, List.copyOf(artifacts.keySet()));
                return incremental(client, destinations.getFirst(), dryRun, "Repository " + repo + "\nCommit " + commit,
                        snapshot, files);
            } finally {
                g.files.discard(client, artifacts.values());
            }
        }
        if (args.containsKey("fileIds") == args.containsKey("localFiles")
                || (profile != null && !args.containsKey("fileIds"))) {
            return Map.of("success", false, "error", "Specify exactly one permitted file source");
        }
        try (var snapshot = g.files.snapshot(client, strings(args.get("localFiles"), 16),
                strings(args.get("fileIds"), 16), g.local)) {
            var files = paths(dir, snapshot, List.of());
            if (name.equals("compare_files")) {
                var host = destinations.getFirst().host();
                return Map.of("success", true, "hostId", host.getId(), "files", compare(client, host, files));
            }
            return deploy(client, name, dryRun, destinations, profile, profile == null ? "" : "Template " + profile.name(),
                    snapshot, files);
        }
    }

    private List<Destination> batch(Client client, Object hosts) {
        if (!(hosts instanceof List<?> ids) || ids.isEmpty() || ids.size() > 16) {
            throw new IllegalArgumentException("Expected 1–16 host IDs");
        }
        var unique = new HashSet<Integer>();
        var destinations = new ArrayList<Destination>();
        for (var id : ids) {
            if (!(id instanceof Integer || id instanceof Long)) throw new IllegalArgumentException("Expected host ID");
            var host = g.host(client, id);
            if (!unique.add(host.getId())) throw new IllegalArgumentException("Duplicate host ID");
            destinations.add(new Destination(host));
        }
        return destinations;
    }

    private List<File> paths(String dir, Snapshot snapshot, List<String> paths) {
        var files = new ArrayList<File>();
        var unique = new HashSet<String>();
        for (var copy : snapshot.copies()) {
            String basename = copy.path().getFileName().toString();
            String relative = paths.isEmpty() ? basename : paths.get(files.size());
            // deployScoped always uploads to the literal basename in the selected directory.
            if (!relative.substring(relative.lastIndexOf('/') + 1).equals(basename)
                    || !unique.add(relative.toLowerCase(Locale.ROOT))) {
                throw new SecurityException("Invalid or duplicate deployment path");
            }
            files.add(new File(dir + "/" + relative, copy));
        }
        return files;
    }

    private Map<String, Object> incremental(Client client, Destination target, boolean dryRun, String source,
                                            Snapshot snapshot, List<File> files) throws IOException {
        current(client, target, null);
        var differences = compare(client, target.host(), files);
        var changed = new ArrayList<File>();
        for (int i = 0; i < files.size(); i++) {
            if (!"unchanged".equals(differences.get(i).get("status"))) changed.add(files.get(i));
        }
        var result = new LinkedHashMap<String, Object>();
        result.put("hostId", target.host().getId());
        result.put("comparison", differences);
        result.put("skipped", files.size() - changed.size());
        if (changed.isEmpty()) {
            result.put("success", true);
            result.put("dryRun", dryRun);
            result.put("results", List.of());
        } else {
            result.putAll(deploy(client, "deploy_changes", dryRun, List.of(target), null, source, snapshot, changed));
        }
        return result;
    }

    private List<Map<String, Object>> compare(Client client, HostServerConfig host, List<File> files) throws IOException {
        for (var file : files) g.scoped(client, host, file.remote(), false);
        var results = new ArrayList<Map<String, Object>>();
        try (var session = g.reads.sessions().open(host); var ops = session.newChannel()) {
            for (var file : files) {
                g.active(client);
                boolean exists = ops.verifyPath(file.remote(), false);
                long size = exists ? ops.stat(file.remote()).getSize() : -1;
                String status = !exists ? "missing" : file.matches(ops, size) ? "unchanged" : "changed";
                results.add(Map.of("remotePath", file.remote(), "size", file.copy().size(),
                        "sha256", file.copy().sha256(), "remoteSize", size, "status", status));
            }
        }
        return results;
    }

    private Map<String, Object> deploy(Client client, String operation, boolean dryRun, List<Destination> destinations,
                          Profile profile, String source, Snapshot snapshot, List<File> files) throws IOException {
        boolean reload = operation.equals("hot_reload");
        for (var destination : destinations) {
            var host = destination.host();
            for (var file : files) {
                g.scoped(client, host, file.directory(), true);
                g.scoped(client, host, file.remote(), true);
            }
            if (!dryRun) g.guard.checkWritePathAllowed(g.literal(host.getBackupDir()));
            if (reload) validateReload(client, host, profile, files);
        }
        // Collect every approval before the first write, so denying the final host cancels the whole batch.
        var approvals = new LinkedHashMap<Integer, String>();
        if (!dryRun) {
            for (var destination : destinations) {
                current(client, destination, profile);
                String details = changes(destination.host(), files, reload ? profile.hotReload() : null);
                approvals.put(destination.target().id(), details);
                g.approve(client, operation, destination.host(), source.isEmpty() ? details : source + "\n" + details);
            }
            snapshot.verify();
            for (var destination : destinations) current(client, destination, profile);
        }
        var groups = files.stream().collect(Collectors.groupingBy(File::directory, LinkedHashMap::new,
                Collectors.mapping(f -> f.copy().path().toString(), Collectors.toList())));
        var results = new ArrayList<Map<String, Object>>();
        boolean written = false;
        for (var destination : destinations) {
            var host = destination.host();
            try {
                current(client, destination, profile);
                if (!dryRun && !approvals.get(host.getId()).equals(changes(host, files, reload ? profile.hotReload() : null))) {
                    throw new SecurityException("Destination changed during approval");
                }
                for (var group : groups.entrySet()) {
                    WorkflowTasks.progress(40 + 50 * results.size() / (destinations.size() * groups.size()),
                            (dryRun ? "Previewing" : "Deploying") + " host #" + host.getId());
                    current(client, destination, profile);
                    var deployment = g.deploys.deployScoped(host, group.getValue(), group.getKey(), dryRun);
                    var item = g.deployment(deployment);
                    item.put("hostId", host.getId());
                    results.add(item);
                    written |= !dryRun && (deployment.isSuccess() || deployment.getFiles().stream()
                            .anyMatch(f -> Boolean.TRUE.equals(f.getUploaded())));
                    if (!deployment.isSuccess()) return failed(dryRun, results, written);
                }
                if (reload && !dryRun) reload(client, destination, profile, files);
            } catch (Exception e) {
                WorkflowTasks.checkpoint();
                if (results.isEmpty()) throw e;
                return failed(dryRun, results, written);
            }
        }
        return Map.of("success", true, "dryRun", dryRun, "results", results);
    }

    private Map<String, Object> failed(boolean dryRun, List<Map<String, Object>> results, boolean written) {
        return Map.of("success", false, "partial", written, "dryRun", dryRun, "results", results,
                "error", "Release stopped. Review completed steps and backup IDs before retrying.");
    }

    private void current(Client client, Destination destination, Profile profile) {
        WorkflowTasks.checkpoint();
        g.active(client);
        var target = destination.target();
        if (!target.equals(new Target(destination.host())) || !target.equals(new Target(g.host(client, target.id())))
                || (profile != null && !profile.equals(g.profile(client, profile.name())))) {
            throw new SecurityException("Release target changed");
        }
    }

    private String changes(HostServerConfig host, List<File> files, String script) {
        var details = new StringBuilder();
        try (var session = g.reads.sessions().open(host); var ops = session.newChannel()) {
            for (var file : files) {
                WorkflowTasks.checkpoint();
                details.append(ops.verifyPath(file.remote(), false) ? "UPDATE " : "ADD ")
                        .append(file.remote()).append(" (").append(file.copy().size())
                        .append(" bytes) SHA-256 ").append(file.copy().sha256()).append('\n');
            }
            if (script != null) {
                if (!ops.verifyPath(script, false)) throw new SecurityException("Reload script missing");
                details.append("RELOAD ").append(script);
            }
        }
        return details.toString();
    }

    private void validateReload(Client client, HostServerConfig host, Profile profile, List<File> files) throws IOException {
        // The relay permits a command name, not a pinned absolute executable. Never fall back to PATH.
        String script = g.literal(profile.hotReload());
        if (host.isAgentChannel() || !script.endsWith("/retransform.sh")
                || script.startsWith(g.literal(client.remoteRoot()) + "/")
                || script.startsWith(g.literal(host.getBackupDir()) + "/")) {
            throw new SecurityException("Requires a trusted reload script outside writable directories on SSH");
        }
        for (var file : files) {
            try (var in = new DataInputStream(Files.newInputStream(file.copy().path()))) {
                if (!file.remote().endsWith(".class") || file.copy().size() < 4 || in.readInt() != 0xCAFEBABE) {
                    throw new IllegalArgumentException("Expected Java class files");
                }
            }
        }
    }

    private void reload(Client client, Destination destination, Profile profile, List<File> files) throws IOException {
        WorkflowTasks.progress(95, "Verifying deployed classes and reloading");
        try (var session = g.reads.sessions().open(destination.host()); var ops = session.newChannel()) {
            for (var file : files) {
                current(client, destination, profile);
                if (!ops.verifyPath(profile.hotReload(), false) || !ops.verifyPath(file.remote(), false)
                        || !file.matches(ops, ops.stat(file.remote()).getSize())) {
                    throw new SecurityException("Reload target changed");
                }
                current(client, destination, profile);
                String command = EasySshClient.escapeShellArg(profile.hotReload()) + " "
                        + EasySshClient.escapeShellArg(file.remote());
                if (session.exec(command, 30_000).getExitCode() != 0) throw new IOException("Reload failed");
            }
        }
    }
}
