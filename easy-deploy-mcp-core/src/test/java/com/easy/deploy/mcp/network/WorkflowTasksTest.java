package com.easy.deploy.mcp.network;

import com.easy.deploy.mcp.network.McpApi.Client;
import com.easy.deploy.mcp.network.McpApi.Role;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.*;

class WorkflowTasksTest {
    @TempDir Path data;
    private McpStore store;
    private WorkflowTasks tasks;
    private Client owner;
    private Client other;

    private Client issue() {
        return store.issue("same name", Role.OPERATOR, Set.of(1, 2), "", "/app",
                WorkflowCatalog.permissions(Role.OPERATOR), Set.of(), Set.of()).client();
    }

    @BeforeEach void setup() {
        store = new McpStore(data);
        tasks = new WorkflowTasks(store, data);
        owner = issue();
        other = issue();
    }

    @AfterEach void stop() { tasks.close(); }

    private static Map<String, Object> task(Object response) {
        return Map.of("taskId", ((Map<?, ?>) response).get("taskId"));
    }

    private Map<?, ?> call(String name, Map<String, Object> args) {
        return (Map<?, ?>) tasks.call(owner, name, args);
    }

    private void until(Map<String, Object> id, String status) {
        await().atMost(5, TimeUnit.SECONDS).until(() -> status.equals(call("get_task_status", id).get("status")));
    }

    @Test void cancellationDuringApprovalSurvivesClearedInterruptAndIsOwnerOnly() throws Exception {
        var waiting = new CountDownLatch(1);
        var wrote = new AtomicBoolean();
        var id = task(tasks.submit(owner, "restart_service", Map.of(), () -> {
            WorkflowTasks.progress(30, "Review");
            tasks.waiting(true);
            waiting.countDown();
            try {
                new CountDownLatch(1).await(10, TimeUnit.SECONDS);
            } catch (InterruptedException ignored) {
                // A desktop dialog may consume the interrupt before returning control.
            } finally {
                tasks.waiting(false);
            }
            WorkflowTasks.checkpoint();
            wrote.set(true);
            return Map.of("success", true);
        }));
        assertTrue(waiting.await(5, TimeUnit.SECONDS));
        assertEquals("WAITING_APPROVAL", call("get_task_status", id).get("status"));
        assertEquals(30, tasks.all().getFirst().get("progress"));
        for (var tool : List.of("get_task_status", "get_task_logs", "cancel_task")) {
            assertThrows(SecurityException.class, () -> tasks.call(other, tool, id));
        }
        assertEquals(true, call("cancel_task", id).get("success"));
        until(id, "CANCELLED");
        assertFalse(wrote.get());
        assertFalse(tasks.cancel((String) id.get("taskId")));
    }

    @Test void reportPersistsPartialResultsWithoutPathsOrCredentials() throws Exception {
        var details = Map.of("success", true, "hostId", 1, "backupTaskId", "91", "files",
                List.of(Map.of("remotePath", "/app/private-abc.txt", "uploaded", true)));
        var result = Map.of("success", false, "partial", true,
                "results", List.of(details, Map.of("hostId", 2, "success", false)));
        var id = task(tasks.submit(owner, "deploy_batch", Map.of("dryRun", false), () -> {
            WorkflowTasks.progress(50, "Bearer hidden-secret");
            return result;
        }));
        until(id, "PARTIAL");
        assertEquals(result, call("get_task_status", id).get("result"));
        assertFalse(call("get_task_logs", id).toString().contains("hidden-secret"));
        tasks.close();
        tasks = new WorkflowTasks(store, data);
        var report = (Map<?, ?>) call("generate_deploy_report", id).get("report");
        assertEquals("PARTIAL", report.get("status"));
        assertEquals(1, report.get("changedCount"));
        assertEquals(2, report.get("hostCount"));
        assertTrue(report.toString().contains("91"));
        assertEquals(List.of(report), call("list_deployments", Map.of()).get("deployments"));
        assertThrows(SecurityException.class, () -> tasks.call(other, "generate_deploy_report", id));
        assertEquals(List.of(), ((Map<?, ?>) tasks.call(other, "list_deployments", Map.of())).get("deployments"));
        String database = Files.readString(data.resolve("desktop-mcp.db"), StandardCharsets.ISO_8859_1);
        assertFalse(database.contains("private-abc") || database.contains("hidden-secret"));
        store.revoke(owner.id());
        assertThrows(SecurityException.class, () -> call("generate_deploy_report", id));
    }

    @Test void blockingCallsPreserveResultsAndReportFailuresWithoutExceptionText() throws Exception {
        var id = task(tasks.track(owner, "deploy_files", Map.of(), () -> Map.of("success", true)));
        assertEquals("SUCCEEDED", call("get_task_status", id).get("status"));
        assertEquals(true, ((Map<?, ?>) call("generate_deploy_report", id).get("report")).get("dryRun"));
        assertThrows(SecurityException.class, () -> tasks.track(owner, "rollback", Map.of(), () -> {
            throw new SecurityException("sensitive internal detail");
        }));
        assertFalse(tasks.all().toString().contains("sensitive"));
        assertEquals("FAILED", tasks.all().getFirst().get("status"));
        assertEquals(1, call("list_deployments", Map.of("limit", 1)).get("total"));
        assertEquals(false, call("list_deployments", Map.of("limit", 101)).get("success"));
    }

    @Test void boundedQueueRejectsOverflowAndRechecksRevocationWhenStarting() throws Exception {
        var release = new CountDownLatch(1);
        var started = new CountDownLatch(4);
        var ran = new AtomicBoolean();
        try {
            for (int i = 0; i < 4; i++) {
                tasks.submit(other, "compile_files", Map.of(), () -> {
                    started.countDown();
                    release.await(10, TimeUnit.SECONDS);
                    return Map.of("success", true);
                });
            }
            assertTrue(started.await(5, TimeUnit.SECONDS));
            for (int i = 0; i < 16; i++) {
                task(tasks.submit(owner, "compile_files", Map.of(), () -> {
                    ran.set(true);
                    return Map.of("success", true);
                }));
            }
            assertEquals(false, ((Map<?, ?>) tasks.submit(owner, "compile_files", Map.of(), () -> null)).get("success"));
            assertTrue(tasks.cancel((String) tasks.all().getFirst().get("taskId")));
            store.revoke(owner.id());
        } finally {
            release.countDown();
        }
        await().atMost(5, TimeUnit.SECONDS).until(() -> tasks.all().stream()
                .noneMatch(row -> Set.of("QUEUED", "RUNNING").contains(row.get("status"))));
        assertFalse(ran.get());
        assertEquals(1, tasks.all().stream().filter(row -> row.get("status").equals("CANCELLED")).count());
    }
}
