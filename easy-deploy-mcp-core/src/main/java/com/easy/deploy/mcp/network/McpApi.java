package com.easy.deploy.mcp.network;

import java.io.InputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/** Contracts shared by the desktop, network transport and tool policy. */
public final class McpApi {
    private McpApi() {}

    private static final Pattern CONTROL = Pattern.compile("[\\p{Cc}\\p{Zl}\\p{Zp}]");

    public enum Role { READ_ONLY, DEVELOPER, OPERATOR }

    public record Client(String id, String name, Role role, Set<Integer> hostIds,
                         String localRoot, String remoteRoot, Set<String> permissions,
                         Set<String> repositories, Set<String> environments) {
        /** Existing callers retain only the original tool set, even as new tools are added. */
        public Client(String id, String name, Role role, Set<Integer> hostIds, String localRoot, String remoteRoot) {
            this(id, name, role, hostIds, localRoot, remoteRoot, WorkflowCatalog.legacy(role), Set.of(), Set.of());
        }

        public Client {
            hostIds = Set.copyOf(hostIds);
            permissions = Set.copyOf(permissions);
            repositories = Set.copyOf(repositories);
            environments = Set.copyOf(environments);
            if (!WorkflowCatalog.permissions(role).containsAll(permissions)) {
                throw new IllegalArgumentException("Selected tools exceed the permissions of this role.");
            }
            for (String repository : repositories) {
                Path path = Path.of(repository);
                if (!path.isAbsolute() || path.getParent() == null || !path.normalize().toString().equals(repository)
                        || CONTROL.matcher(repository).find()) {
                    throw new IllegalArgumentException("Select an absolute repository path.");
                }
            }
            for (String environment : environments) {
                if (environment.isBlank() || CONTROL.matcher(environment).find()) {
                    throw new IllegalArgumentException("Select a valid environment.");
                }
            }
        }
    }

    /** Desktop-defined targets only. Blank fields disable the associated operations. */
    public record Profile(String name, int hostId, String remoteDir, String healthUrl, String service, String hotReload) {
        public Profile {
            name = Objects.toString(name, "").strip();
            remoteDir = Objects.toString(remoteDir, "").strip();
            healthUrl = Objects.toString(healthUrl, "").strip();
            service = Objects.toString(service, "").strip();
            hotReload = Objects.toString(hotReload, "").strip();
            if (name.isEmpty() || name.length() > 80 || CONTROL.matcher(name).find() || hostId <= 0) {
                throw new IllegalArgumentException("Select a host and enter a profile name of 1 to 80 characters.");
            }
            if (!remoteDir.isEmpty()) {
                if (!literalPath(remoteDir) || remoteDir.equals("/")) {
                    throw new IllegalArgumentException("Enter a literal absolute deployment directory below '/'.");
                }
                if (remoteDir.endsWith("/")) remoteDir = remoteDir.substring(0, remoteDir.length() - 1);
            }
            if (!healthUrl.isEmpty() && !healthEndpoint(healthUrl)) {
                throw new IllegalArgumentException("Use an HTTP(S) URL without credentials, query or fragment.");
            }
            if (!service.isEmpty() && !service.matches("[a-zA-Z0-9_][a-zA-Z0-9_.@-]{0,245}")) {
                throw new IllegalArgumentException("Enter a single systemd service name.");
            }
            if (!hotReload.isEmpty() && (remoteDir.isEmpty() || !literalPath(hotReload) || !hotReload.endsWith("/retransform.sh")
                    || hotReload.equals(remoteDir) || hotReload.startsWith(remoteDir + "/"))) {
                throw new IllegalArgumentException("Set a deployment directory and a trusted retransform.sh path outside it.");
            }
        }

        private static boolean healthEndpoint(String value) {
            try {
                URI uri = new URI(value);
                return ("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
                        && uri.getHost() != null && uri.getUserInfo() == null
                        && uri.getPort() != 0 && uri.getPort() <= 65535
                        && uri.getQuery() == null && uri.getFragment() == null;
            } catch (URISyntaxException e) {
                return false;
            }
        }
    }

    // JSch can interpret wildcards and backslash quoting even without a shell.
    static boolean literalPath(String path) {
        return path != null && path.length() <= 2048 && path.startsWith("/") && !path.contains("//")
                && !path.contains("..") && !path.contains("/./") && !path.endsWith("/.")
                && path.equals(path.strip()) && path.matches("[/\\p{L}\\p{N}_.@+ =,:()-]+");
    }

    public record Issued(Client client, String token) {
        @Override public String toString() { return "Issued[client=" + client.id() + "]"; }
    }

    public record Settings(String bindAddress, int port, boolean autoStart, String keyStore) {
        public boolean local() { return "127.0.0.1".equals(bindAddress); }
        public String endpoint() { return (local() ? "http://" : "https://") + bindAddress + ":" + port + "/mcp"; }
    }

    public record Audit(long time, String client, String operation, String result, long durationMs) {}
    public record Approval(String client, String operation, String target, String details) {}

    public interface Approver {
        boolean approve(Approval request);
    }

    public interface Access {
        Client authenticate(String token);
        boolean active(Client client);
        void audit(String client, String operation, String result, long durationMs);
        default List<Profile> profiles() { return List.of(); }
    }

    public interface Gateway {
        List<Map<String, Object>> tools(Client client);
        Object call(Client client, String name, Map<String, Object> args) throws Exception;
        Map<String, Object> upload(Client client, String filename, InputStream body) throws Exception;
    }
}
