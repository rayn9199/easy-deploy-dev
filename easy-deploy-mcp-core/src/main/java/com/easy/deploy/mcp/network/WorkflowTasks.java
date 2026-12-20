package com.easy.deploy.mcp.network;

import com.easy.deploy.mcp.network.McpApi.Access;
import com.easy.deploy.mcp.network.McpApi.Client;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Bounded, listener-local work queue. Only the issuing authorization can inspect or cancel a task. */
public final class WorkflowTasks implements AutoCloseable {
    private static final Logger LOG = LoggerFactory.getLogger(WorkflowTasks.class);
    private static final ThreadLocal<Task> CURRENT = new ThreadLocal<>();
    private final ThreadPoolExecutor workers = new ThreadPoolExecutor(4, 4, 0, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(16), Thread.ofPlatform().daemon().name("mcp-workflow-", 1).factory());
    private final LinkedHashMap<String, Task> tasks = new LinkedHashMap<>();
    private final Access access;
    private final DeploymentHistory history;
    private volatile boolean closed;

    public WorkflowTasks(Access access, Path dataDir) {
        this.access = access;
        history = new DeploymentHistory(access instanceof McpStore store ? store : new McpStore(dataDir));
    }

    private enum Status { QUEUED, RUNNING, WAITING_APPROVAL, CANCELLING, CANCELLED, SUCCEEDED, PARTIAL, FAILED }

    private static final class Task {
        final String id = UUID.randomUUID().toString();
        final long time = System.currentTimeMillis();
        final String operation;
        final String owner;
        final String client;
        final boolean deployment;
        final boolean dryRun;
        final ArrayDeque<String> logs = new ArrayDeque<>();
        volatile Status status = Status.QUEUED;
        int progress;
        long finished;
        Thread runner;
        Object result;
        Map<String, Object> details = Map.of();

        Task(Client c, String name, Map<String, Object> args) {
            owner = c.id();
            client = c.name();
            operation = name;
            deployment = DeploymentHistory.OPERATIONS.contains(name);
            dryRun = !"rollback".equals(name) && !Boolean.FALSE.equals(args.get("dryRun"));
            log("Queued");
        }

        void log(String message) {
            if (logs.size() == 100) logs.removeFirst();
            String safe = McpStore.redact(message).replaceAll("\\p{C}", " ");
            logs.addLast(Instant.now() + " " + safe.substring(0, Math.min(256, safe.length())));
        }

        synchronized boolean cancel() {
            if (finished != 0 || status == Status.CANCELLING) return false;
            if (runner == null) {
                finished = System.currentTimeMillis();
                status = Status.CANCELLED;
                log("Cancelled before execution");
            } else {
                status = Status.CANCELLING;
                log("Cancellation requested. Completed changes are not rolled back.");
                runner.interrupt();
            }
            return true;
        }

        Map<String, Object> summary() {
            var data = new LinkedHashMap<String, Object>();
            data.put("taskId", id);
            data.put("operation", operation);
            data.put("status", status.name());
            data.put("progress", progress);
            data.put("time", time);
            data.put("durationMs", Math.max(0, (finished == 0 ? System.currentTimeMillis() : finished) - time));
            if (deployment) data.put("dryRun", dryRun);
            data.putAll(details);
            return data;
        }

        synchronized Map<String, Object> desktop() {
            var data = summary();
            data.put("clientId", owner);
            data.put("client", client);
            data.put("logs", List.copyOf(logs));
            return data;
        }
    }

    private void authorize(Client client) {
        if (closed || client == null || !access.active(client)) throw new SecurityException("Client inactive");
    }

    private synchronized void register(Task task) {
        if (closed) throw new SecurityException("Listener stopped");
        var it = tasks.values().iterator();
        while (tasks.size() >= 100 && it.hasNext()) {
            Task old = it.next();
            synchronized (old) {
                if (old.finished != 0 && old.runner == null) it.remove();
            }
        }
        if (tasks.size() >= 100) throw new RejectedExecutionException();
        tasks.put(task.id, task);
    }

    Object submit(Client c, String name, Map<String, Object> args, Callable<Object> action) {
        authorize(c);
        var task = new Task(c, name, args);
        try {
            register(task);
            workers.submit(() -> run(task, c, action, true));
        } catch (RejectedExecutionException busy) {
            synchronized (this) { tasks.remove(task.id); }
            return Map.of("success", false, "error", "Task queue full. Try again later.");
        }
        return Map.of("success", true, "taskId", task.id, "status", task.status.name());
    }

    Object track(Client c, String name, Map<String, Object> args, Callable<Object> action) throws Exception {
        authorize(c);
        var task = new Task(c, name, args);
        register(task);
        Object result = run(task, c, action, false);
        if (!(result instanceof Map<?, ?> values)) return result;
        Map<Object, Object> copy = new LinkedHashMap<>(values);
        copy.put("taskId", task.id);
        return copy;
    }

    private Object run(Task task, Client c, Callable<Object> action, boolean async) throws Exception {
        synchronized (task) {
            if (task.status == Status.CANCELLED) throw new CancellationException();
            task.runner = Thread.currentThread();
            task.status = Status.RUNNING;
            task.log("Started");
        }
        CURRENT.set(task);
        Object result = null;
        Status outcome = Status.FAILED;
        try {
            authorize(c);
            checkpoint();
            result = action.call();
            outcome = Status.SUCCEEDED;
            if (result instanceof Map<?, ?> map) {
                if (Boolean.FALSE.equals(map.get("success"))) outcome = Status.FAILED;
                if (Boolean.TRUE.equals(map.get("partial")) ||
                        (map.get("restoredFiles") instanceof List<?> restored && !restored.isEmpty()
                                && outcome == Status.FAILED)) outcome = Status.PARTIAL;
            }
            return result;
        } catch (CancellationException | InterruptedException cancelled) {
            outcome = Status.CANCELLED;
            throw cancelled;
        } catch (Exception failure) {
            if (!async) throw failure;
            // Never return backend exception text or credentials to a polling client.
            String reason = failure instanceof SecurityException ? "Authorization, path or approval check failed"
                    : failure instanceof IllegalArgumentException ? "Invalid arguments or unavailable input files"
                    : "Task execution failed";
            result = Map.of("success", false, "error", reason);
            return result;
        } finally {
            CURRENT.remove();
            Map<String, Object> summary;
            synchronized (task) {
                // A completed write may win a race with cancellation. Preserve the actual outcome.
                if (task.status == Status.CANCELLING && outcome == Status.FAILED) outcome = Status.CANCELLED;
                task.finished = System.currentTimeMillis();
                if (task.deployment) task.details = DeploymentHistory.details(result);
                summary = task.summary();
                summary.put("status", outcome.name());
                if (outcome == Status.SUCCEEDED) summary.put("progress", 100);
            }
            // A failed audit write must not make the caller retry an already completed deployment.
            if (task.deployment) {
                try { history.save(task.owner, summary); }
                catch (RuntimeException e) { LOG.warn("Could not save deployment history for {}", task.id); }
            }
            synchronized (task) {
                task.runner = null;
                task.status = outcome;
                if (outcome == Status.SUCCEEDED) task.progress = 100;
                task.result = async ? result : null;
                if (result instanceof Map<?, ?> value && value.get("error") instanceof String reason) {
                    task.log(reason);
                }
                task.log(outcome.name());
            }
            if (async) {
                access.audit(task.owner, task.operation + ".task", outcome.name(), (long) summary.get("durationMs"));
            }
        }
    }

    static void checkpoint() {
        var task = CURRENT.get();
        if (Thread.currentThread().isInterrupted() || task != null && task.status == Status.CANCELLING) {
            throw new CancellationException();
        }
    }

    static void progress(int percent, String safeLog) {
        checkpoint();
        var task = CURRENT.get();
        if (task == null) return;
        synchronized (task) {
            task.progress = Math.clamp(percent, task.progress, 99);
            if (safeLog != null && !safeLog.isBlank()) task.log(safeLog);
        }
    }

    void waiting(boolean waiting) {
        var task = CURRENT.get();
        if (task == null) return;
        synchronized (task) {
            if (task.status == Status.CANCELLING) return;
            task.status = waiting ? Status.WAITING_APPROVAL : Status.RUNNING;
            task.log(waiting ? "Waiting for desktop approval" : "Approval prompt closed");
        }
    }

    Object call(Client c, String name, Map<String, Object> args) {
        authorize(c);
        if ("list_deployments".equals(name)) {
            Object limit = args.getOrDefault("limit", 20);
            if (!(limit instanceof Integer || limit instanceof Long)
                    || ((Number) limit).longValue() < 1 || ((Number) limit).longValue() > 100) {
                return Map.of("success", false, "error", "Use an integer limit from 1 to 100");
            }
            var deployments = history.find(c.id(), null, ((Number) limit).intValue());
            return Map.of("success", true, "deployments", deployments, "total", deployments.size());
        }
        if (!(args.get("taskId") instanceof String id) || id.isBlank()) throw new SecurityException("Task unavailable");
        if ("generate_deploy_report".equals(name)) {
            var reports = history.find(c.id(), id, 1);
            if (reports.isEmpty()) throw new SecurityException("Deployment report unavailable");
            return Map.of("success", true, "report", reports.getFirst());
        }
        Task task;
        synchronized (this) { task = tasks.get(id); }
        if (task == null || !task.owner.equals(c.id())) throw new SecurityException("Task unavailable");
        synchronized (task) {
            var data = task.summary();
            data.put("success", true);
            switch (name) {
                case "get_task_status" -> {
                    if (task.result != null) data.put("result", task.result);
                }
                case "get_task_logs" -> data.put("logs", List.copyOf(task.logs));
                case "cancel_task" -> {
                    return Map.of("success", task.cancel(), "taskId", id, "status", task.status.name());
                }
                default -> throw new SecurityException("Tool unavailable");
            }
            return data;
        }
    }

    public synchronized List<Map<String, Object>> all() {
        return tasks.reversed().values().stream().map(Task::desktop).toList();
    }

    public synchronized boolean cancel(String taskId) {
        var task = tasks.get(taskId);
        return task != null && task.cancel();
    }

    @Override public synchronized void close() {
        closed = true;
        tasks.values().forEach(Task::cancel);
        workers.shutdownNow();
    }
}
