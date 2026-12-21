package com.easy.deploy.mcp.network;

import com.easy.deploy.core.reader.security.CredentialCipher;
import com.easy.deploy.mcp.network.McpApi.Access;
import com.easy.deploy.mcp.network.McpApi.Audit;
import com.easy.deploy.mcp.network.McpApi.Client;
import com.easy.deploy.mcp.network.McpApi.Issued;
import com.easy.deploy.mcp.network.McpApi.Profile;
import com.easy.deploy.mcp.network.McpApi.Role;
import com.easy.deploy.mcp.network.McpApi.Settings;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.sqlite.SQLiteConfig;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

public final class McpStore implements Access {
    private static final Settings DEFAULTS = new Settings("127.0.0.1", 17890, false, "");
    private static final int AUDIT_LIMIT = 500;
    private static final int NAME_LIMIT = 80;
    private static final int AUDIT_TEXT_LIMIT = 96;
    private static final int SECRET_BYTES = 32;
    private static final String TOKEN_PREFIX = "edmcp_";
    private static final Pattern TOKEN = Pattern.compile(
            TOKEN_PREFIX + "[0-9a-f-]{36}\\.[A-Za-z0-9_-]{43}");
    private static final Pattern BEARER = Pattern.compile("(?i)\\bbearer\\s+\\S+");
    private static final Pattern CONTROL = Pattern.compile("[\\p{Cc}\\p{Zl}\\p{Zp}]");
    private static final Pattern OCTET = Pattern.compile("0|[1-9][0-9]{0,2}");
    private static final DateTimeFormatter TIMESTAMP = DateTimeFormatter
            .ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());

    private static final ObjectMapper JSON = new ObjectMapper();
    private record Grants(Set<String> permissions, Set<String> repositories, Set<String> environments) {}

    private final SecureRandom random = new SecureRandom();
    private final SQLiteConfig config = new SQLiteConfig();
    private final String jdbcUrl;

    private final java.util.function.Supplier<List<String>> configuredRepositories;

    public McpStore(Path directory) {
        this(directory, WorkflowCatalog::repositories);
    }

    McpStore(Path directory, java.util.function.Supplier<List<String>> configuredRepositories) {
        this.configuredRepositories = configuredRepositories;
        try {
            Path database = Files.createDirectories(directory.toAbsolutePath().normalize())
                    .resolve("desktop-mcp.db");
            prepareDatabaseFile(database);
            jdbcUrl = "jdbc:sqlite:" + database.toUri().toASCIIString();
        } catch (IOException e) {
            throw new IllegalStateException("Could not prepare desktop MCP storage.", e);
        }
        config.setBusyTimeout(3000);
        withConnection(connection -> {
            try (Statement statement = connection.createStatement()) {
                statement.executeUpdate("""
                        CREATE TABLE IF NOT EXISTS listener_settings (
                            singleton INTEGER PRIMARY KEY CHECK (singleton = 1),
                            bind_address TEXT NOT NULL,
                            port INTEGER NOT NULL,
                            auto_start INTEGER NOT NULL,
                            key_store TEXT NOT NULL
                        )
                        """);
                statement.executeUpdate("""
                        CREATE TABLE IF NOT EXISTS clients (
                            id TEXT PRIMARY KEY,
                            name TEXT NOT NULL,
                            role TEXT NOT NULL,
                            host_ids TEXT NOT NULL,
                            local_root TEXT NOT NULL,
                            remote_root TEXT NOT NULL,
                            salt BLOB NOT NULL,
                            token_hash BLOB NOT NULL,
                            last_seen INTEGER,
                            grants TEXT,
                            token_cipher TEXT
                        )
                        """);
                // Existing rows retain their original grants and hash-only credentials.
                try (ResultSet columns = statement.executeQuery("SELECT name FROM pragma_table_info('clients')")) {
                    var names = new java.util.HashSet<String>();
                    while (columns.next()) names.add(columns.getString(1));
                    if (!names.contains("grants")) statement.executeUpdate("ALTER TABLE clients ADD COLUMN grants TEXT");
                    if (!names.contains("token_cipher")) statement.executeUpdate("ALTER TABLE clients ADD COLUMN token_cipher TEXT");
                }
                statement.executeUpdate("""
                        CREATE TABLE IF NOT EXISTS profiles (
                            name TEXT PRIMARY KEY,
                            host_id INTEGER NOT NULL CHECK (host_id > 0),
                            remote_dir TEXT NOT NULL,
                            health_url TEXT NOT NULL,
                            service TEXT NOT NULL,
                            hot_reload TEXT NOT NULL
                        )
                        """);
                statement.executeUpdate("""
                        CREATE TABLE IF NOT EXISTS audit (
                            id INTEGER PRIMARY KEY,
                            time INTEGER NOT NULL,
                            client TEXT NOT NULL,
                            operation TEXT NOT NULL,
                            result TEXT NOT NULL,
                            duration_ms INTEGER NOT NULL
                        )
                        """);
            }
            return null;
        });
    }

    private static void prepareDatabaseFile(Path database) throws IOException {
        var posix = Files.getFileAttributeView(database, PosixFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        var ownerOnly = PosixFilePermissions.fromString("rw-------");
        try {
            if (posix == null) {
                Files.createFile(database);
            } else {
                Files.createFile(database, PosixFilePermissions.asFileAttribute(ownerOnly));
            }
        } catch (FileAlreadyExistsException e) {
            if (!Files.isRegularFile(database, LinkOption.NOFOLLOW_LINKS)) {
                throw new IOException("Desktop MCP storage must be a regular file.");
            }
            if (posix != null) {
                posix.setPermissions(ownerOnly);
            }
        }
    }

    public synchronized Settings settings() {
        return withConnection(connection -> {
            try (Statement statement = connection.createStatement();
                 ResultSet row = statement.executeQuery("""
                         SELECT bind_address, port, auto_start, key_store FROM listener_settings WHERE singleton = 1
                         """)) {
                if (row.next()) {
                    return new Settings(row.getString("bind_address"), row.getInt("port"),
                            row.getBoolean("auto_start"), row.getString("key_store"));
                }
                return DEFAULTS;
            }
        });
    }

    public synchronized void save(Settings settings) {
        validate(settings);
        withConnection(connection -> {
            try (PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO listener_settings(singleton, bind_address, port, auto_start, key_store)
                    VALUES (1, ?, ?, ?, ?)
                    ON CONFLICT(singleton) DO UPDATE SET bind_address=excluded.bind_address,
                        port=excluded.port, auto_start=excluded.auto_start, key_store=excluded.key_store
                    """)) {
                statement.setString(1, settings.bindAddress());
                statement.setInt(2, settings.port());
                statement.setBoolean(3, settings.autoStart());
                statement.setString(4, Objects.toString(settings.keyStore(), ""));
                statement.executeUpdate();
            }
            return null;
        });
    }

    public static void validate(Settings settings) {
        Objects.requireNonNull(settings, "Settings are required.");
        if (settings.port() < 1 || settings.port() > 65535) {
            throw new IllegalArgumentException("Port must be between 1 and 65535.");
        }
        if (settings.local()) {
            return;
        }
        if (!privateIpv4(settings.bindAddress())) {
            throw new IllegalArgumentException("Bind address must be 127.0.0.1 or a private IPv4 address.");
        }
        if (settings.autoStart()) {
            throw new IllegalArgumentException("Auto-start is available only on 127.0.0.1.");
        }
        Path keyStore = Path.of(Objects.toString(settings.keyStore(), ""));
        if (!keyStore.isAbsolute() || !Files.isRegularFile(keyStore) || !Files.isReadable(keyStore)) {
            throw new IllegalArgumentException("Select a readable PKCS#12 keystore file.");
        }
    }

    private static boolean privateIpv4(String address) {
        if (address == null || address.length() > 15) {
            return false;
        }
        String[] parts = address.split("\\.", -1);
        if (parts.length != 4) {
            return false;
        }
        int[] octets = new int[4];
        for (int i = 0; i < parts.length; i++) {
            if (!OCTET.matcher(parts[i]).matches()) {
                return false;
            }
            octets[i] = Integer.parseInt(parts[i]);
            if (octets[i] > 255) {
                return false;
            }
        }
        return octets[0] == 10
                || (octets[0] == 172 && octets[1] >= 16 && octets[1] <= 31)
                || (octets[0] == 192 && octets[1] == 168);
    }

    @Override
    public synchronized List<Profile> profiles() {
        return withConnection(connection -> {
            List<Profile> profiles = new ArrayList<>();
            try (Statement statement = connection.createStatement();
                 ResultSet rows = statement.executeQuery("SELECT * FROM profiles ORDER BY name")) {
                while (rows.next()) {
                    profiles.add(new Profile(rows.getString("name"), rows.getInt("host_id"),
                            rows.getString("remote_dir"), rows.getString("health_url"),
                            rows.getString("service"), rows.getString("hot_reload")));
                }
            }
            return List.copyOf(profiles);
        });
    }

    public synchronized void saveProfile(Profile profile) {
        if (!profile.name().equals(redact(profile.name()))) {
            throw new IllegalArgumentException("Profile names cannot contain tokens.");
        }
        withConnection(connection -> {
            try (PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO profiles(name, host_id, remote_dir, health_url, service, hot_reload)
                    VALUES (?, ?, ?, ?, ?, ?)
                    ON CONFLICT(name) DO UPDATE SET host_id=excluded.host_id, remote_dir=excluded.remote_dir,
                        health_url=excluded.health_url, service=excluded.service, hot_reload=excluded.hot_reload
                    """)) {
                statement.setString(1, profile.name());
                statement.setInt(2, profile.hostId());
                statement.setString(3, profile.remoteDir());
                statement.setString(4, profile.healthUrl());
                statement.setString(5, profile.service());
                statement.setString(6, profile.hotReload());
                statement.executeUpdate();
            }
            return null;
        });
    }

    public synchronized void deleteProfile(String name) {
        withConnection(connection -> {
            try (PreparedStatement statement = connection.prepareStatement("DELETE FROM profiles WHERE name = ?")) {
                statement.setString(1, name);
                statement.executeUpdate();
            }
            return null;
        });
    }

    public synchronized List<Client> clients() {
        return withConnection(connection -> {
            List<Client> clients = new ArrayList<>();
            try (Statement statement = connection.createStatement();
                 ResultSet rows = statement.executeQuery("SELECT * FROM clients ORDER BY rowid DESC")) {
                while (rows.next()) {
                    clients.add(client(rows));
                }
            }
            return List.copyOf(clients);
        });
    }

    public synchronized Issued issue(String name, Role role, Set<Integer> hostIds,
                                     String localRoot, String remoteRoot) {
        if (role == null) throw new IllegalArgumentException("Select a role.");
        return issue(name, role, hostIds, localRoot, remoteRoot, WorkflowCatalog.legacy(role), Set.of(), Set.of());
    }

    public synchronized Issued issue(String name, Role role, Set<Integer> hostIds,
                                     String localRoot, String remoteRoot, Set<String> permissions,
                                     Set<String> repositories, Set<String> environments) {
        Client client = validateClient(UUID.randomUUID().toString(), name, role, hostIds, localRoot, remoteRoot,
                permissions, repositories, environments);
        byte[] secret = new byte[SECRET_BYTES];
        byte[] salt = new byte[SECRET_BYTES];
        random.nextBytes(secret);
        random.nextBytes(salt);
        String token = TOKEN_PREFIX + client.id() + "." + Base64.getUrlEncoder().withoutPadding().encodeToString(secret);
        Arrays.fill(secret, (byte) 0);
        withConnection(connection -> {
            try (PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO clients(name, role, host_ids, local_root, remote_root, grants, id, salt, token_hash, token_cipher)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """)) {
                bindClient(statement, client);
                statement.setBytes(8, salt);
                statement.setBytes(9, hash(salt, token));
                statement.setString(10, CredentialCipher.encrypt(token));
                statement.executeUpdate();
            }
            return null;
        });
        return new Issued(client, token);
    }

    public synchronized Client update(Client prior, String name, Role role, Set<Integer> hostIds,
                                      String localRoot, String remoteRoot, Set<String> permissions,
                                      Set<String> repositories, Set<String> environments) {
        Client next = validateClient(prior.id(), name, role, hostIds, localRoot, remoteRoot,
                permissions, repositories, environments);
        if (!active(prior)) throw new IllegalStateException("Authorization changed. Refresh the list.");
        return withConnection(connection -> {
            try (var statement = connection.prepareStatement("""
                    UPDATE clients SET name=?, role=?, host_ids=?, local_root=?, remote_root=?, grants=? WHERE id=?
                    """)) {
                bindClient(statement, next);
                if (statement.executeUpdate() != 1) throw new IllegalStateException("Authorization no longer available.");
            }
            return next;
        });
    }

    private static void bindClient(PreparedStatement statement, Client client) throws SQLException {
        statement.setString(1, client.name());
        statement.setString(2, client.role().name());
        statement.setString(3, client.hostIds().stream().sorted().map(String::valueOf).collect(Collectors.joining(",")));
        statement.setString(4, client.localRoot());
        statement.setString(5, client.remoteRoot());
        try {
            statement.setString(6, JSON.writeValueAsString(
                    new Grants(client.permissions(), client.repositories(), client.environments())));
        } catch (JsonProcessingException e) {
            throw new SQLException("Could not encode client grants.", e);
        }
        statement.setString(7, client.id());
    }

    /** Only called by the local authorization dialog. A hash-only legacy token cannot be displayed yet. */
    public synchronized java.util.Optional<Issued> reveal(Client expected) {
        return withConnection(connection -> {
            try (var query = connection.prepareStatement("SELECT * FROM clients WHERE id=?")) {
                query.setString(1, expected.id());
                try (var row = query.executeQuery()) {
                    if (!row.next() || !expected.equals(client(row))) throw new IllegalStateException("Authorization changed.");
                    String cipher = row.getString("token_cipher");
                    if (cipher == null) return java.util.Optional.empty();
                    if (!CredentialCipher.isV3(cipher)) throw new IllegalStateException("Invalid credential format.");
                    String token = CredentialCipher.decrypt(cipher);
                    if (!token.startsWith(TOKEN_PREFIX + expected.id() + ".") ||
                            !MessageDigest.isEqual(row.getBytes("token_hash"), hash(row.getBytes("salt"), token))) {
                        throw new IllegalStateException("Credential mismatch.");
                    }
                    return java.util.Optional.of(new Issued(expected, token));
                }
            }
        });
    }

    private Client validateClient(String id, String name, Role role, Set<Integer> hostIds,
                                  String localRoot, String remoteRoot, Set<String> permissions,
                                  Set<String> repositories, Set<String> environments) {
        String clientName = Objects.toString(name, "").strip();
        if (clientName.isEmpty() || clientName.length() > NAME_LIMIT || CONTROL.matcher(clientName).find()
                || !clientName.equals(redact(clientName))) {
            throw new IllegalArgumentException("Enter a client name of 1 to 80 characters.");
        }
        if (role == null || hostIds == null || hostIds.stream().anyMatch(hostId -> hostId == null || hostId <= 0)) {
            throw new IllegalArgumentException("Select a valid role and explicit host IDs.");
        }
        if (permissions == null || repositories == null || environments == null) {
            throw new IllegalArgumentException("Explicit client scopes are required.");
        }
        Set<String> roots = repositories.stream().map(McpStore::localRoot).collect(Collectors.toUnmodifiableSet());
        if (!roots.isEmpty() && !configuredRepositories.get().containsAll(roots)) {
            throw new IllegalArgumentException("Select configured repositories only.");
        }
        return new Client(id, clientName, role, hostIds,
                localRoot(localRoot), remoteRoot(remoteRoot), permissions, roots, environments);
    }

    private static String localRoot(String root) {
        if (root == null || root.isBlank()) {
            return "";
        }
        Path path = Path.of(root).normalize();
        if (!path.isAbsolute() || path.getParent() == null || CONTROL.matcher(root).find()) {
            throw new IllegalArgumentException("Local root must be an existing absolute directory below the filesystem root.");
        }
        try {
            Path real = path.toRealPath();
            if (real.getParent() != null && Files.isDirectory(real, LinkOption.NOFOLLOW_LINKS)) {
                return real.toString();
            }
        } catch (IOException e) {
            throw new IllegalArgumentException("Local root could not be resolved.", e);
        }
        throw new IllegalArgumentException("Local root must be an existing directory below the filesystem root.");
    }

    private static String remoteRoot(String root) {
        if (root == null || root.isBlank()) {
            return "";
        }
        if (!root.startsWith("/") || root.indexOf('\\') >= 0 || CONTROL.matcher(root).find()) {
            throw new IllegalArgumentException("Remote root must be an absolute POSIX path.");
        }
        List<String> names = Arrays.stream(root.split("/")).filter(name -> !name.isEmpty()).toList();
        if (names.isEmpty() || names.contains("..") || names.contains(".")) {
            throw new IllegalArgumentException("Remote root must be below '/' and omit '.' and '..' segments.");
        }
        return "/" + String.join("/", names);
    }

    @Override
    public synchronized Client authenticate(String token) {
        if (token == null || token.length() != TOKEN_PREFIX.length() + 80 || !TOKEN.matcher(token).matches()) {
            return null;
        }
        String id = token.substring(TOKEN_PREFIX.length(), TOKEN_PREFIX.length() + 36);
        return withConnection(connection -> {
            Client client;
            String encrypted = null;
            try (PreparedStatement statement = connection.prepareStatement("SELECT * FROM clients WHERE id = ?")) {
                statement.setString(1, id);
                try (ResultSet row = statement.executeQuery()) {
                    if (!row.next() || !MessageDigest.isEqual(row.getBytes("token_hash"), hash(row.getBytes("salt"), token))) {
                        return null;
                    }
                    client = client(row);
                    if (row.getString("token_cipher") == null) {
                        // Migrate only after successful verification. A missing key must not break existing callers.
                        try { encrypted = CredentialCipher.encrypt(token); }
                        catch (RuntimeException unavailable) { /* Retry on the next authenticated request. */ }
                    }
                }
            }
            try (PreparedStatement statement = connection.prepareStatement("UPDATE clients SET last_seen = ?, token_cipher = COALESCE(token_cipher, ?) WHERE id = ?")) {
                statement.setLong(1, System.currentTimeMillis());
                statement.setString(2, encrypted);
                statement.setString(3, id);
                return statement.executeUpdate() == 1 ? client : null;
            }
        });
    }

    private static byte[] hash(byte[] salt, String token) {
        try {
            // A separately generated 256-bit bearer secret needs no password stretching.
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(salt);
            return digest.digest(token.getBytes(StandardCharsets.US_ASCII));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable.", e);
        }
    }

    @Override
    public synchronized boolean active(Client client) {
        if (client == null) {
            return false;
        }
        return withConnection(connection -> {
            try (PreparedStatement statement = connection.prepareStatement("SELECT * FROM clients WHERE id = ?")) {
                statement.setString(1, client.id());
                try (ResultSet row = statement.executeQuery()) {
                    return row.next() && client.equals(client(row));
                }
            }
        });
    }

    public synchronized void revoke(String id) {
        withConnection(connection -> {
            try (PreparedStatement statement = connection.prepareStatement("DELETE FROM clients WHERE id = ?")) {
                statement.setString(1, id);
                statement.executeUpdate();
            }
            return null;
        });
    }

    private static Client client(ResultSet row) throws SQLException {
        String ids = row.getString("host_ids");
        Set<Integer> hostIds = ids.isEmpty() ? Set.of() :
                Arrays.stream(ids.split(",")).map(Integer::valueOf).collect(Collectors.toUnmodifiableSet());
        Role role = Role.valueOf(row.getString("role"));
        String encoded = row.getString("grants");
        try {
            Grants grants = encoded == null ? new Grants(WorkflowCatalog.legacy(role), Set.of(), Set.of())
                    : JSON.readValue(encoded, Grants.class);
            return new Client(row.getString("id"), row.getString("name"), role, hostIds,
                    row.getString("local_root"), row.getString("remote_root"),
                    grants.permissions(), grants.repositories(), grants.environments());
        } catch (JsonProcessingException e) {
            throw new SQLException("Could not read client grants.", e);
        }
    }

    public synchronized String lastSeen(String id) {
        return withConnection(connection -> {
            try (PreparedStatement statement = connection.prepareStatement("SELECT last_seen FROM clients WHERE id = ?")) {
                statement.setString(1, id);
                try (ResultSet row = statement.executeQuery()) {
                    if (row.next()) {
                        long time = row.getLong(1);
                        if (!row.wasNull()) {
                            return TIMESTAMP.format(Instant.ofEpochMilli(time));
                        }
                    }
                    return "";
                }
            }
        });
    }

    @Override
    public synchronized void audit(String client, String operation, String result, long durationMs) {
        withConnection(connection -> {
            connection.setAutoCommit(false);
            try (PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO audit(time, client, operation, result, duration_ms)
                    VALUES (?, COALESCE((SELECT name || ' (' || id || ')' FROM clients WHERE id = ?), ?), ?, ?, ?)
                    """);
                 PreparedStatement trim = connection.prepareStatement("""
                    DELETE FROM audit WHERE id IN (SELECT id FROM audit ORDER BY id DESC LIMIT -1 OFFSET ?)
                    """)) {
                statement.setLong(1, System.currentTimeMillis());
                statement.setString(2, client);
                statement.setString(3, summary(client));
                statement.setString(4, summary(operation));
                statement.setString(5, summary(result));
                statement.setLong(6, Math.max(durationMs, 0L));
                statement.executeUpdate();
                trim.setInt(1, AUDIT_LIMIT);
                trim.executeUpdate();
                connection.commit();
            } catch (SQLException e) {
                connection.rollback();
                throw e;
            }
            return null;
        });
    }

    public synchronized List<Audit> history() {
        return withConnection(connection -> {
            List<Audit> history = new ArrayList<>();
            try (Statement statement = connection.createStatement();
                 ResultSet rows = statement.executeQuery(
                         "SELECT time, client, operation, result, duration_ms FROM audit ORDER BY id DESC")) {
                while (rows.next()) {
                    history.add(new Audit(rows.getLong("time"), rows.getString("client"),
                            rows.getString("operation"), rows.getString("result"), rows.getLong("duration_ms")));
                }
            }
            return List.copyOf(history);
        });
    }

    private static String summary(String value) {
        String clean = CONTROL.matcher(redact(Objects.toString(value, ""))).replaceAll(" ").strip();
        return clean.length() <= AUDIT_TEXT_LIMIT ? clean : clean.substring(0, AUDIT_TEXT_LIMIT);
    }

    static String redact(String value) {
        return BEARER.matcher(TOKEN.matcher(value).replaceAll("[redacted]")).replaceAll("[redacted]");
    }

    <T> T withConnection(SqlOperation<T> operation) {
        try (Connection connection = config.createConnection(jdbcUrl)) {
            return operation.apply(connection);
        } catch (SQLException e) {
            throw new IllegalStateException("Could not access desktop MCP storage.", e);
        }
    }

    @FunctionalInterface
    interface SqlOperation<T> {
        T apply(Connection connection) throws SQLException;
    }
}
