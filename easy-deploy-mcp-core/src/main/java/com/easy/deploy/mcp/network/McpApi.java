package com.easy.deploy.mcp.network;

import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Contracts shared by the desktop, network transport and tool policy. */
public final class McpApi {
    private McpApi() {}

    public enum Role { READ_ONLY, DEVELOPER, OPERATOR }

    public record Client(String id, String name, Role role, Set<Integer> hostIds,
                         String localRoot, String remoteRoot) {
        public Client {
            hostIds = Set.copyOf(hostIds);
        }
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
    }

    public interface Gateway {
        List<Map<String, Object>> tools(Client client);
        Object call(Client client, String name, Map<String, Object> args) throws Exception;
        Map<String, Object> upload(Client client, String filename, InputStream body) throws Exception;
    }
}
