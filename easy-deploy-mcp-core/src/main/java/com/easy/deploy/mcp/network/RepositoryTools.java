package com.easy.deploy.mcp.network;

import com.easy.deploy.mcp.network.McpApi.Client;
import com.easy.deploy.mcp.network.NetworkGateway.InvalidInput;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.eclipse.jgit.treewalk.filter.TreeFilter;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import static com.easy.deploy.mcp.network.NetworkGateway.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

/** Local Git objects only. Neither a client path nor a revision expression can select a repository or revision. */
final class RepositoryTools {
    private final NetworkGateway g;
    private final Supplier<List<String>> configured;

    RepositoryTools(NetworkGateway g) {
        this(g, WorkflowCatalog::repositories);
    }

    RepositoryTools(NetworkGateway g, Supplier<List<String>> configured) {
        this.g = g;
        this.configured = configured;
    }

    private List<String> allowed(Client c) {
        g.active(c);
        return configured.get().stream().filter(c.repositories()::contains).toList();
    }

    private static String id(String root) {
        return UUID.nameUUIDFromBytes(root.getBytes(UTF_8)).toString();
    }

    private Repository open(Client c, String repository) throws IOException {
        Path root = allowed(c).stream().filter(s -> id(s).equals(repository)).map(Path::of).findFirst()
                .orElseThrow(() -> new SecurityException("Repository unavailable"));
        Path git = root.resolve(".git");
        if (!root.equals(root.toRealPath()) || !Files.isDirectory(git, NOFOLLOW_LINKS)
                || !Files.isDirectory(git.resolve("objects"), NOFOLLOW_LINKS)
                || Files.exists(git.resolve("objects/info/alternates"), NOFOLLOW_LINKS)) {
            throw new SecurityException("Invalid repository");
        }
        return new FileRepositoryBuilder().setWorkTree(root.toFile()).setGitDir(git.toFile()).setMustExist(true).build();
    }

    Object call(Client c, String name, Map<String, Object> args) throws Exception {
        if (name.equals("list_repositories")) {
            var repos = allowed(c).stream().map(s -> Map.of("id", id(s), "name", Path.of(s).getFileName().toString(),
                    "type", "git")).toList();
            return Map.of("success", true, "repositories", repos, "total", repos.size());
        }
        try (Repository repo = open(c, string(args.get("repository")))) {
            return switch (name) {
                case "list_commits" -> {
                    int max = limit(args.getOrDefault("limit", 20), 100);
                    var commits = history(repo, max).stream().map(r -> Map.of("commit", r.name(),
                            "author", summary(r.getAuthorIdent() == null ? "" : r.getAuthorIdent().getName()),
                            "subject", summary(r.getShortMessage()), "time", r.getCommitTime() * 1000L, "parents", r.getParentCount())).toList();
                    yield Map.of("success", true, "commits", commits, "total", commits.size());
                }
                case "get_commit_changes" -> {
                    var commit = commit(repo, string(args.get("commit")));
                    var entries = changes(repo, commit, 501);
                    yield Map.of("success", true, "commit", commit.name(), "changes", entries.stream().limit(500)
                            .map(e -> Map.of("path", e.path, "type", e.type)).toList(), "truncated", entries.size() > 500);
                }
                case "compile_files" -> {
                    var inputs = strings(args.get("files"), 16);
                    if (inputs.isEmpty() || inputs.stream().anyMatch(p -> !p.endsWith(".java"))) {
                        throw new InvalidInput("Select 1–16 committed Java sources relative to the repository");
                    }
                    var head = history(repo, 1);
                    if (head.isEmpty()) throw new InvalidInput("Repository has no commits");
                    var revision = head.getFirst();
                    var result = stage(c, repo, revision, inputs);
                    yield Map.of("success", true, "commit", revision.name(), "artifacts", result,
                            "fileIds", List.copyOf(result.values()));
                }
                default -> throw new SecurityException("Unknown repository operation");
            };
        }
    }

    private static String summary(String text) {
        String safe = McpStore.redact(text).replaceAll("[\\p{C}\\p{Zl}\\p{Zp}]", " ");
        return safe.substring(0, Math.min(200, safe.length()));
    }

    private static List<RevCommit> history(Repository repo, int max) throws IOException {
        var head = repo.resolve(Constants.HEAD);
        if (head == null) return List.of();
        var commits = new ArrayList<RevCommit>();
        try (RevWalk walk = new RevWalk(repo)) {
            walk.setRetainBody(true);
            walk.markStart(walk.parseCommit(head));
            while (commits.size() < max) {
                WorkflowTasks.checkpoint();
                RevCommit revision = walk.next();
                if (revision == null) break;
                commits.add(revision);
            }
        }
        return commits;
    }

    private static RevCommit commit(Repository repo, String id) throws IOException {
        if (!id.matches("[0-9a-f]{40}")) throw new InvalidInput("Use a full commit ID from list_commits");
        return history(repo, 100).stream().filter(c -> c.name().equals(id)).findFirst()
                .orElseThrow(() -> new InvalidInput("Select one of the latest 100 commits on HEAD"));
    }

    private record Change(String path, String type) {}

    private static List<Change> changes(Repository repo, RevCommit revision, int max) throws IOException {
        var entries = new ArrayList<Change>();
        try (TreeWalk tree = new TreeWalk(repo); RevWalk walk = new RevWalk(repo)) {
            tree.addTree(revision.getTree());
            if (revision.getParentCount() > 0) {
                tree.addTree(walk.parseCommit(revision.getParent(0)).getTree());
                tree.setFilter(TreeFilter.ANY_DIFF);
            }
            tree.setRecursive(true);
            while (entries.size() < max && tree.next()) {
                WorkflowTasks.checkpoint();
                String type = tree.getFileMode(0) == FileMode.MISSING ? "DELETE" :
                        tree.getTreeCount() == 1 || tree.getFileMode(1) == FileMode.MISSING ? "ADD" : "MODIFY";
                entries.add(new Change(tree.getPathString(), type));
            }
        }
        return entries;
    }

    Map<String, String> artifacts(Client c, String repository, String commit) throws Exception {
        try (Repository repo = open(c, repository)) {
            RevCommit revision = commit(repo, commit);
            List<Change> files = changes(repo, revision, 17);
            if (files.isEmpty() || files.size() > 16 || files.stream().anyMatch(e -> e.type.equals("DELETE"))) {
                throw new InvalidInput("Choose a commit with 1–16 added or modified files and no deletions");
            }
            return stage(c, repo, revision, files.stream().map(Change::path).toList());
        }
    }

    private Map<String, String> stage(Client c, Repository repo, RevCommit revision, List<String> inputs) throws Exception {
        Map<String, byte[]> sources = new LinkedHashMap<>();
        Map<String, byte[]> artifacts = new LinkedHashMap<>();
        int remaining = 128 << 20;
        int javaRemaining = 2 << 20;
        for (String path : inputs) {
            check(path);
            boolean java = path.endsWith(".java");
            try (TreeWalk entry = TreeWalk.forPath(repo, path, revision.getTree())) {
                if (entry == null || !path.equals(entry.getPathString()) || (entry.getFileMode(0) != FileMode.REGULAR_FILE
                        && entry.getFileMode(0) != FileMode.EXECUTABLE_FILE)) {
                    throw new InvalidInput("Select regular files in the specified commit");
                }
                var blob = repo.open(entry.getObjectId(0), Constants.OBJ_BLOB);
                if (blob.getSize() > Math.min(remaining, java ? javaRemaining : McpFiles.MAX_FILE_BYTES)) {
                    throw new InvalidInput("Batch exceeds 2 MiB of Java, 64 MiB per file or 128 MiB in total");
                }
                byte[] bytes = blob.getBytes();
                remaining -= bytes.length;
                if (java) {
                    javaRemaining -= bytes.length;
                    sources.put(path, bytes);
                } else {
                    add(artifacts, path.replaceFirst("^(?:.*/)?src/main/resources/", ""), bytes);
                }
            }
        }
        if (!sources.isEmpty()) {
            Path root = repo.getWorkTree().toPath();
            g.require(c, "compile_files");
            g.approveClient(c, "compile_files", root.getFileName() + " @ " + revision.name(),
                    String.join("\n", sources.keySet()));
            if (!allowed(c).contains(root.toString())) throw new SecurityException("Repository no longer authorized");
            g.active(c);
            WorkflowTasks.progress(20, "Compiling committed Java sources");
            RepositoryCompiler.compile(root, sources, artifacts);
        }
        g.active(c);
        Map<String, String> uploads = new LinkedHashMap<>();
        try {
            for (var entry : artifacts.entrySet()) {
                WorkflowTasks.checkpoint();
                String filename = Path.of(entry.getKey()).getFileName().toString();
                var uploaded = g.files.upload(c, filename, new ByteArrayInputStream(entry.getValue()));
                uploads.put(entry.getKey(), (String) uploaded.get("fileId"));
            }
            return uploads;
        } catch (RuntimeException failure) {
            g.files.discard(c, uploads.values());
            throw failure;
        }
    }

    static void add(Map<String, byte[]> outputs, String path, byte[] bytes) {
        check(path);
        if (outputs.keySet().stream().anyMatch(path::equalsIgnoreCase)
                || outputs.values().stream().mapToLong(a -> a.length).sum() + bytes.length > (128L << 20)) {
            throw new InvalidInput("Duplicate output path or oversized batch");
        }
        outputs.put(path, bytes);
    }

    private static void check(String path) {
        if (path.length() > 1024) throw new InvalidInput("Repository path too long");
        try {
            for (String part : path.split("/", -1)) McpFiles.checkName(part);
        } catch (IllegalArgumentException unsafe) {
            throw new InvalidInput("Unsafe or sensitive repository path");
        }
    }
}
