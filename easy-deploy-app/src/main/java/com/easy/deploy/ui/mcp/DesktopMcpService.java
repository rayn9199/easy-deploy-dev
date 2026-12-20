package com.easy.deploy.ui.mcp;

import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.easy.deploy.core.util.AppPaths;
import com.easy.deploy.mcp.network.McpApi.*;
import com.easy.deploy.mcp.network.McpHttpServer;
import com.easy.deploy.mcp.network.McpStore;
import com.easy.deploy.mcp.network.NetworkGateway;
import com.easy.deploy.mcp.network.WorkflowTasks;
import com.easy.deploy.mcp.security.EasyMcpSecurityGuard;
import com.easy.deploy.mcp.service.EasyMcpHostService;
import com.easy.deploy.mcp.support.EasyMcpJson;
import com.easy.deploy.mcp.tool.EasyBackupTool;
import com.easy.deploy.mcp.tool.EasyDeployTool;
import com.easy.deploy.mcp.tool.EasyRemoteReadTool;
import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Component;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

@Component
public final class DesktopMcpService {
    private final EasyMcpHostService hosts;
    private final EasyRemoteReadTool reads;
    private final EasyDeployTool deploys;
    private final EasyBackupTool backups;
    private final EasyMcpSecurityGuard guard;
    private final Path directory;
    private final AtomicBoolean reviewing = new AtomicBoolean();
    private volatile Approver approver = request -> false;
    private volatile Runnable onStatus = () -> {};
    private volatile String error = "";
    private volatile Instance instance;
    private McpStore store;
    private boolean destroyed;

    @org.springframework.beans.factory.annotation.Autowired
    public DesktopMcpService(EasyMcpHostService hosts, EasyRemoteReadTool reads,
                             EasyDeployTool deploys, EasyBackupTool backups, EasyMcpSecurityGuard guard) {
        this(hosts, reads, deploys, backups, guard, AppPaths.dataDir().toPath());
    }

    DesktopMcpService(EasyMcpHostService hosts, EasyRemoteReadTool reads, EasyDeployTool deploys,
                      EasyBackupTool backups, EasyMcpSecurityGuard guard, Path directory) {
        this.directory = directory;
        this.hosts = hosts;
        this.reads = reads;
        this.deploys = deploys;
        this.backups = backups;
        this.guard = guard;
    }

    public synchronized McpStore store() {
        if (store == null) store = new McpStore(directory);
        return store;
    }

    public WorkflowTasks tasks() {
        Instance current = instance;
        return current == null ? null : current.gateway.tasks();
    }

    public List<HostServerConfig> hosts() { return hosts.findAll(); }
    public String startupError() { return error; }
    public boolean running() { return current() != null; }

    public Settings current() {
        Instance live = instance;
        return live != null && live.server.running() ? live.settings : null;
    }

    public void setApprover(Approver callback) { approver = Objects.requireNonNull(callback); }

    public void setStatusListener(Runnable callback) {
        onStatus = Objects.requireNonNull(callback);
        callback.run();
    }

    public void autoStart() {
        try {
            Settings settings = store().settings();
            if (settings.autoStart() && settings.local()) start(settings, new char[0]);
        } catch (Exception ex) {
            // The deployment desktop must remain usable even if the port is occupied.
            error = Objects.toString(ex.getMessage(), ex.getClass().getSimpleName());
            onStatus.run();
        }
    }

    public synchronized void start(Settings settings, char[] password) throws Exception {
        try {
            if (destroyed || instance != null) throw new IllegalStateException("MCP unavailable or already running");
            McpStore.validate(settings);
            Instance next = new Instance(settings, store());
            try {
                next.server.start(settings, password);
                store().save(settings);
                error = "";
                instance = next;
                next.enabled = true;
            } catch (Exception ex) {
                next.close();
                throw ex;
            }
        } catch (Exception ex) {
            if (instance == null) error = Objects.toString(ex.getMessage(), ex.getClass().getSimpleName());
            throw ex;
        } finally {
            // Wipe credentials after both successful and failed starts.
            if (password != null) Arrays.fill(password, '\0');
            onStatus.run();
        }
    }

    public synchronized void stop() {
        Instance live = instance;
        instance = null;
        try {
            if (live != null) live.close();
        } finally {
            onStatus.run();
        }
    }

    @PreDestroy
    public synchronized void shutdown() {
        destroyed = true;
        onStatus = () -> {};
        stop();
    }

    public String config(Client client, String token) {
        Settings settings = current();
        if (settings == null) settings = store().settings();
        return EasyMcpJson.toJson(Map.of("mcpServers", Map.of("easy-deploy", Map.of(
                "type", "http", "url", settings.endpoint(), "headers", Map.of(
                "Authorization", "Bearer " + token)))));
    }

    /** Each listener has its own lifetime. A restart never reactivates a pending approval. */
    private final class Instance implements Access, AutoCloseable {
        private final Settings settings;
        private final McpStore registry;
        private final NetworkGateway gateway;
        private final McpHttpServer server;
        private volatile boolean enabled;

        Instance(Settings settings, McpStore registry) {
            this.settings = settings;
            this.registry = registry;
            gateway = new NetworkGateway(this, this::approve, settings.local(), directory,
                    hosts, reads, deploys, backups, guard);
            server = new McpHttpServer(this, gateway);
        }

        private boolean approve(Approval request) {
            if (!enabled || !reviewing.compareAndSet(false, true)) return false;
            try {
                return approver.approve(request) && enabled;
            } finally {
                reviewing.set(false);
            }
        }

        @Override public List<Profile> profiles() { return enabled ? registry.profiles() : List.of(); }
        @Override public Client authenticate(String token) { return enabled ? registry.authenticate(token) : null; }
        @Override public boolean active(Client client) { return enabled && registry.active(client); }
        @Override public void audit(String client, String operation, String result, long durationMs) {
            registry.audit(client, operation, result, durationMs);
        }

        @Override public void close() {
            enabled = false;
            try {
                server.close();
            } finally {
                gateway.close();
            }
        }
    }
}
