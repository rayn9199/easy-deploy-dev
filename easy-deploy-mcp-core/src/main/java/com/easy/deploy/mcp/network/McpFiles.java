package com.easy.deploy.mcp.network;

import com.easy.deploy.mcp.network.McpApi.Client;
import com.easy.deploy.mcp.network.McpApi.Role;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.channels.Channels;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.SecureDirectoryStream;
import java.nio.file.attribute.PosixFilePermission;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static java.nio.file.StandardOpenOption.CREATE_NEW;
import static java.nio.file.StandardOpenOption.READ;

/** Short-lived client uploads and private deployment copies owned by one server run. */
public final class McpFiles implements AutoCloseable {
    public static final long MAX_FILE_BYTES = 64L << 20;
    private static final long MAX_BATCH_BYTES = 128L << 20;
    private static final long TTL = Duration.ofMinutes(30).toMillis();
    private static final Pattern NAME = Pattern.compile("[\\p{L}\\p{N}_][\\p{L}\\p{N}_.+ -]{0,179}");
    private static final Pattern SENSITIVE = Pattern.compile(
            "(?:^|[._ -])(?:env|credentials?|secrets?|passwords?|passwd|shadow|tokens?|private[-_]?key|"
            + "authorized_keys|id_(?:rsa|dsa|ecdsa|ed25519)|pem|key|ppk|p12|pfx|jks|keystore|db|sqlite3?)(?:$|[._ -])");

    private record FileCopy(Path path, long size, String sha256) {}
    private record Upload(String owner, String filename, FileCopy copy, long expiresAt) {}

    private final Map<String, Upload> uploads = new HashMap<>();
    private final Semaphore transfers = new Semaphore(4);
    private final Semaphore snapshots = new Semaphore(4);
    private final Path staging;
    private final Clock clock;
    private final ScheduledExecutorService cleaner = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().daemon().name("mcp-file-expiry").factory());
    private volatile boolean closed;

    public McpFiles(Path dataDir) {
        this(dataDir, Clock.systemUTC());
    }

    McpFiles(Path dataDir, Clock clock) {
        this.clock = clock;
        try {
            staging = Files.createTempDirectory(Files.createDirectories(dataDir).toRealPath(), ".mcp-");
        } catch (IOException e) {
            throw new IllegalStateException("Cannot create MCP staging directory");
        }
        cleaner.scheduleWithFixedDelay(this::expire, 1, 1, TimeUnit.MINUTES);
    }

    public Map<String, Object> upload(Client client, String filename, InputStream body) {
        requireWriter(client);
        checkName(filename);
        if (closed || !transfers.tryAcquire()) {
            throw new IllegalArgumentException("File transfer unavailable");
        }
        // Never hold the registry lock while streaming a request body.
        String id = UUID.randomUUID().toString();
        Path path = staging.resolve(id);
        boolean retained = false;
        try {
            FileCopy copy = copy(body, path, MAX_FILE_BYTES);
            long expiry = register(client.id(), id, filename, copy);
            retained = true;
            return Map.of("fileId", id, "filename", filename, "size", copy.size(),
                    "sha256", copy.sha256(), "expiresAt", expiry);
        } catch (IOException e) {
            throw new IllegalArgumentException("Upload failed");
        } finally {
            if (!retained) delete(path);
            transfers.release();
            if (closed) delete(staging);
        }
    }

    private synchronized long register(String owner, String id, String name, FileCopy copy) {
        expire();
        long total = copy.size();
        long owned = copy.size();
        int count = 1;
        for (Upload entry : uploads.values()) {
            total += entry.copy().size();
            if (entry.owner().equals(owner)) {
                owned += entry.copy().size();
                count++;
            }
        }
        if (closed || count > 32 || owned > (256L << 20) || total > (1L << 30) || uploads.size() >= 512) {
            throw new IllegalArgumentException("Upload quota unavailable");
        }
        long expiry = clock.millis() + TTL;
        uploads.put(id, new Upload(owner, name, copy, expiry));
        return expiry;
    }

    private synchronized Upload lookup(Client client, String id) {
        Upload entry = uploads.get(id);
        if (entry == null || !entry.owner().equals(client.id()) || clock.millis() >= entry.expiresAt()) {
            throw new IllegalArgumentException("Unknown or expired fileId");
        }
        return entry;
    }

    public Snapshot snapshot(Client client, List<String> localFiles, List<String> fileIds, boolean local) {
        requireWriter(client);
        boolean fromDisk = localFiles != null && !localFiles.isEmpty();
        boolean fromUpload = fileIds != null && !fileIds.isEmpty();
        if (fromDisk == fromUpload || (fromDisk ? localFiles : fileIds).size() > 16) {
            throw new IllegalArgumentException("Specify 1–16 localFiles or fileIds");
        }
        if (fromDisk && (!local || client.localRoot() == null || client.localRoot().isBlank())) {
            throw new IllegalArgumentException("Local file access disabled");
        }
        if (closed || !snapshots.tryAcquire()) {
            throw new IllegalArgumentException("Deployment staging unavailable");
        }

        Path directory = null;
        boolean complete = false;
        try {
            directory = Files.createTempDirectory(staging, "deploy-");
            Set<String> names = new HashSet<>();
            List<FileCopy> files = new ArrayList<>();
            long remaining = MAX_BATCH_BYTES;
            for (String item : fromDisk ? localFiles : fileIds) {
                if (item == null || item.isBlank()) throw new IllegalArgumentException("Missing file");
                Upload upload = fromDisk ? null : lookup(client, item);
                Path source = fromDisk ? localPath(client.localRoot(), item) : upload.copy().path();
                String name = fromDisk ? source.getFileName().toString() : upload.filename();
                checkName(name);
                if (!names.add(name.toLowerCase(Locale.ROOT))) {
                    throw new IllegalArgumentException("Duplicate filename");
                }
                try (InputStream input = open(source)) {
                    FileCopy file = copy(input, directory.resolve(name), Math.min(remaining, MAX_FILE_BYTES));
                    if (fromUpload && !file.sha256().equals(upload.copy().sha256())) {
                        throw new IllegalArgumentException("Uploaded file changed");
                    }
                    remaining -= file.size();
                    files.add(file);
                }
            }
            if (closed) throw new IllegalArgumentException("Deployment staging unavailable");
            Snapshot result = new Snapshot(directory, files, this);
            complete = true;
            return result;
        } catch (IOException | InvalidPathException e) {
            throw new IllegalArgumentException("Deployment file unavailable");
        } finally {
            if (!complete) release(directory);
        }
    }

    private static void requireWriter(Client client) {
        if (client.role() != Role.DEVELOPER && client.role() != Role.OPERATOR) {
            throw new IllegalArgumentException("File access denied");
        }
    }

    private static void checkName(String name) {
        if (name == null || !NAME.matcher(name).matches() || name.endsWith(".") || name.endsWith(" ")
                || name.contains("..") || SENSITIVE.matcher(name.toLowerCase(Locale.ROOT)).find()) {
            throw new IllegalArgumentException("Unsafe or sensitive filename");
        }
    }

    private Path localPath(String configured, String item) throws IOException {
        Path root = Path.of(configured);
        Path file = Path.of(item);
        if (file.getNameCount() > 128 || !root.isAbsolute() || root.getParent() == null || !file.startsWith(root) || file.equals(root)
                || !file.normalize().equals(file) || Files.isSymbolicLink(root)) {
            throw new IllegalArgumentException("File outside permitted directory");
        }
        Path relative = root.relativize(file);
        Path current = root.toRealPath();
        for (Path part : current) {
            if (Set.of(".ssh", ".aws", ".gnupg", ".kube", ".docker", ".git").contains(part.toString().toLowerCase(Locale.ROOT))) {
                throw new IllegalArgumentException("Unsafe local directory");
            }
        }
        for (Path part : relative) {
            checkName(part.toString());
            current = current.resolve(part);
            if (Files.isSymbolicLink(current)) throw new IllegalArgumentException("Links are not allowed");
        }
        if (!current.toRealPath().equals(current) || current.startsWith(staging) || !Files.isRegularFile(current, NOFOLLOW_LINKS)
                || (current.getFileSystem().supportedFileAttributeViews().contains("unix")
                    && (int) Files.getAttribute(current, "unix:nlink", NOFOLLOW_LINKS) != 1)) {
            throw new IllegalArgumentException("Unsafe local file");
        }
        return current;
    }

    // Pin each directory while opening its child on providers supporting openat.
    private static InputStream open(Path file) throws IOException {
        try (DirectoryStream<Path> root = Files.newDirectoryStream(file.getRoot())) {
            if (root instanceof SecureDirectoryStream<Path> secure) {
                return open(secure, file, 0);
            }
            return Files.newInputStream(file, NOFOLLOW_LINKS);
        }
    }

    private static InputStream open(SecureDirectoryStream<Path> parent, Path path, int index) throws IOException {
        Path name = path.getName(index);
        if (index == path.getNameCount() - 1) {
            return Channels.newInputStream(parent.newByteChannel(name, Set.of(READ, NOFOLLOW_LINKS)));
        }
        try (SecureDirectoryStream<Path> child = parent.newDirectoryStream(name, NOFOLLOW_LINKS)) {
            return open(child, path, index + 1);
        }
    }

    private static FileCopy copy(InputStream input, Path target, long limit) throws IOException {
        FileCopy result;
        try (OutputStream output = Files.newOutputStream(target, CREATE_NEW)) {
            result = digest(input, output, target, limit);
        }
        if (target.getFileSystem().supportedFileAttributeViews().contains("posix")) {
            Files.setPosixFilePermissions(target, Set.of(PosixFilePermission.OWNER_READ));
        }
        return result;
    }

    private static FileCopy digest(InputStream input, OutputStream output, Path path, long limit) throws IOException {
        MessageDigest sha;
        try {
            sha = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
        byte[] buffer = new byte[32768];
        long size = 0;
        for (int count; (count = input.read(buffer)) != -1; ) {
            size += count;
            if (size > limit) throw new IllegalArgumentException("File or deployment size limit exceeded");
            sha.update(buffer, 0, count);
            output.write(buffer, 0, count);
        }
        return new FileCopy(path, size, HexFormat.of().formatHex(sha.digest()));
    }

    public static final class Snapshot implements AutoCloseable {
        private final Path directory;
        private final List<FileCopy> files;
        private final McpFiles owner;
        private boolean released;

        private Snapshot(Path directory, List<FileCopy> files, McpFiles owner) {
            this.directory = directory;
            this.files = List.copyOf(files);
            this.owner = owner;
        }

        public List<String> paths() {
            return files.stream().map(file -> file.path().toString()).toList();
        }

        public String summary() {
            return files.stream().map(file -> file.path().getFileName() + " (" + file.size()
                    + " bytes) SHA-256 " + file.sha256()).collect(Collectors.joining("\n"));
        }

        public synchronized void verify() {
            if (released || owner.closed) throw new IllegalArgumentException("Deployment staging unavailable");
            for (FileCopy file : files) {
                try (InputStream input = open(file.path())) {
                    if (!file.equals(digest(input, OutputStream.nullOutputStream(), file.path(), file.size()))) {
                        throw new IllegalArgumentException("Deployment file changed");
                    }
                } catch (IOException e) {
                    throw new IllegalArgumentException("Deployment file unavailable");
                }
            }
        }

        @Override
        public synchronized void close() {
            if (!released) {
                released = true;
                owner.release(directory);
            }
        }
    }

    private void release(Path directory) {
        if (directory != null) {
            if (Files.isDirectory(directory, NOFOLLOW_LINKS)) {
                try (DirectoryStream<Path> children = Files.newDirectoryStream(directory)) {
                    children.forEach(McpFiles::delete);
                } catch (IOException ignored) {
                    // Best-effort cleanup on shutdown or after a failed copy.
                }
            }
            delete(directory);
        }
        snapshots.release();
        if (closed) delete(staging);
    }

    private static void delete(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
            // Another transfer may still hold a handle.
        }
    }

    private synchronized void expire() {
        long now = clock.millis();
        uploads.values().removeIf(upload -> {
            if (!closed && now < upload.expiresAt()) return false;
            delete(upload.copy().path());
            return true;
        });
    }

    @Override
    public synchronized void close() {
        closed = true;
        cleaner.shutdownNow();
        expire();
        delete(staging);
    }
}
