package com.easy.deploy.agent;

import com.easy.deploy.agent.agent.AgentRunner;
import com.easy.deploy.agent.relay.RelayServer;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;

/**
 * EasyDeploy agent 工具入口：同一个 jar 提供 relay 与 agent 两种角色。
 *
 * Relay（任务中继，部署在桌面端与目标机双方可达的位置，如堡垒机或制品服务器）：
 *   java -jar easy-deploy-agent.jar relay --port 8765 --token <token> [--bind 0.0.0.0]
 *
 * Agent（任务执行端，部署在目标机/目标网段，仅需出网访问 relay）：
 *   java -jar easy-deploy-agent.jar agent --relay http://host:8765 --token <token> \
 *       --id agent-1 --roots /data/app,/data/backup [--interval 2] [--heartbeat 30]
 */
public class Main {

    public static void main(String[] args) throws Exception {
        if (args.length < 1) {
            usage();
            System.exit(1);
        }
        Map<String, String> options = parseOptions(args);
        String role = args[0];
        if ("relay".equals(role)) {
            int port = parseInt(options.get("port"), 8765);
            String bind = options.getOrDefault("bind", "0.0.0.0");
            String token = require(options, "token");
            RelayServer relay = new RelayServer(bind, port, token);
            Runtime.getRuntime().addShutdownHook(new Thread(relay::close));
            System.out.println("[main] relay started on " + bind + ":" + relay.getPort());
            new CountDownLatch(1).await();
            return;
        }
        if ("agent".equals(role)) {
            AgentRunner.AgentConfig config = new AgentRunner.AgentConfig();
            config.relayUrl = stripTrailingSlash(require(options, "relay"));
            config.token = require(options, "token");
            config.agentId = require(options, "id");
            config.roots = parseRoots(require(options, "roots"));
            config.pollIntervalSeconds = parseInt(options.get("interval"), 2);
            config.heartbeatSeconds = parseInt(options.get("heartbeat"), 30);
            new AgentRunner(config).run();
            return;
        }
        usage();
        System.exit(1);
    }

    private static void usage() {
        System.out.println("Usage:");
        System.out.println("  java -jar easy-deploy-agent.jar relay --port 8765 --token <token> [--bind 0.0.0.0]");
        System.out.println("  java -jar easy-deploy-agent.jar agent --relay http://host:8765 --token <token>"
                + " --id agent-1 --roots /data/app,/data/backup [--interval 2] [--heartbeat 30]");
    }

    private static Map<String, String> parseOptions(String[] args) {
        Map<String, String> options = new LinkedHashMap<>();
        for (int i = 1; i < args.length - 1; i++) {
            if (args[i].startsWith("--")) {
                options.put(args[i].substring(2), args[i + 1]);
                i++;
            }
        }
        return options;
    }

    private static String require(Map<String, String> options, String key) {
        String value = options.get(key);
        if (value == null || value.isEmpty()) {
            throw new IllegalArgumentException("--" + key + " is required");
        }
        return value;
    }

    private static List<Path> parseRoots(String roots) {
        List<Path> result = new ArrayList<>();
        for (String root : roots.split(",")) {
            if (!root.trim().isEmpty()) {
                result.add(Paths.get(root.trim()));
            }
        }
        if (result.isEmpty()) {
            throw new IllegalArgumentException("--roots must contain at least one directory");
        }
        return result;
    }

    private static String stripTrailingSlash(String url) {
        while (url.endsWith("/")) {
            url = url.substring(0, url.length() - 1);
        }
        return url;
    }

    private static int parseInt(String value, int fallback) {
        try {
            return value == null ? fallback : Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
