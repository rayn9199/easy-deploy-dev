package com.easy.deploy.mcp.service;

import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.easy.deploy.core.reader.beans.config.MultiEnvHostServerConfig;
import com.easy.deploy.core.reader.manager.db.HostDAO;
import com.easy.deploy.mcp.support.EasyMcpException;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * MCP 主机查询服务
 * 复用 core 的 HostDAO 读取 setting.db 中的 easy_host 配置，
 * 所有对外输出均不携带密码（密码仅在建立 SSH 连接时于内存中解密使用）
 */
@Service
public class EasyMcpHostService {

    private final HostDAO hostDAO;

    public EasyMcpHostService(HostDAO hostDAO) {
        this.hostDAO = hostDAO;
    }

    /**
     * 查询全部主机（按环境分组）
     */
    public Map<String, MultiEnvHostServerConfig> findAllGroupByEnv() {
        return hostDAO.findAllGroupByEnv();
    }

    /**
     * 查询全部主机（平铺）
     */
    public List<HostServerConfig> findAll() {
        List<HostServerConfig> all = new ArrayList<>();
        for (MultiEnvHostServerConfig envConfig : findAllGroupByEnv().values()) {
            if (envConfig.getHostServerConfigList() != null) {
                all.addAll(envConfig.getHostServerConfigList());
            }
        }
        return all;
    }

    /**
     * 按标识解析主机：依次匹配 displayName（忽略大小写）、ip、ip:port、ip:port:username
     * 匹配 0 台或多台时抛出业务异常并附可用主机清单（不含敏感信息）
     */
    public HostServerConfig resolveHost(String host) {
        if (host == null || host.isBlank()) {
            throw new EasyMcpException(Messages.get("mcp.host.required"));
        }
        String key = host.trim();
        List<HostServerConfig> all = findAll();
        List<HostServerConfig> matches = all.stream()
                .filter(h -> key.equalsIgnoreCase(h.getDisplayName())
                        || key.equals(h.getIp())
                        || key.equals(h.getIp() + ":" + h.getPort())
                        || key.equals(h.getIp() + ":" + h.getPort() + ":" + h.getUsername()))
                .collect(Collectors.toList());
        if (matches.isEmpty()) {
            throw new EasyMcpException(Messages.get("mcp.host.notFound", key, describeCandidates(all)));
        }
        if (matches.size() > 1) {
            throw new EasyMcpException(Messages.get("mcp.host.ambiguous", key, describeCandidates(matches)));
        }
        return matches.get(0);
    }

    /**
     * 构造 list_servers 工具的输出（密码脱敏：完全不输出密码字段）
     */
    public Map<String, Object> buildServerListResult() {
        Map<String, MultiEnvHostServerConfig> groupMap = findAllGroupByEnv();
        List<Map<String, Object>> envList = new ArrayList<>();
        int total = 0;
        for (Map.Entry<String, MultiEnvHostServerConfig> entry :
                groupMap.entrySet().stream().sorted(Map.Entry.comparingByKey()).collect(Collectors.toList())) {
            Map<String, Object> envNode = new LinkedHashMap<>();
            envNode.put("env", entry.getKey());
            List<Map<String, Object>> servers = new ArrayList<>();
            if (entry.getValue().getHostServerConfigList() != null) {
                for (HostServerConfig host : entry.getValue().getHostServerConfigList()) {
                    servers.add(toSafeServerMap(host));
                }
            }
            total += servers.size();
            envNode.put("servers", servers);
            envList.add(envNode);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("total", total);
        result.put("envs", envList);
        return result;
    }

    /**
     * 主机信息转为脱敏 Map（供各工具复用，绝不包含密码与令牌）
     */
    public Map<String, Object> toSafeServerMap(HostServerConfig host) {
        Map<String, Object> node = new LinkedHashMap<>();
        node.put("id", host.getId());
        node.put("displayName", host.getDisplayName());
        node.put("ip", host.getIp());
        node.put("port", host.getPort());
        node.put("username", host.getUsername());
        node.put("authType", host.isKeyAuth() ? HostServerConfig.AUTH_TYPE_KEY : HostServerConfig.AUTH_TYPE_PASSWORD);
        node.put("baseDir", host.getBaseDir());
        node.put("backupDir", host.getBackupDir());
        node.put("channelType", host.getChannelType());
        if (!host.isAgentChannel()) {
            node.put("allowLegacyRsaHostKey", host.isAllowLegacyRsaHostKey());
        }
        if (host.hasJumpConfig()) {
            node.put("jumpAllowLegacyRsaHostKey", host.isJumpAllowLegacyRsaHostKey());
            node.put("jumpHost", host.getJumpHost());
            node.put("jumpPort", host.getJumpPort());
            node.put("jumpUsername", host.getJumpUsername());
            node.put("jumpAuthType", host.isJumpKeyAuth()
                    ? HostServerConfig.AUTH_TYPE_KEY : HostServerConfig.AUTH_TYPE_PASSWORD);
        }
        if (host.isAgentChannel()) {
            node.put("agentRelayUrl", host.getAgentRelayUrl());
            node.put("agentId", host.getAgentId());
        }
        return node;
    }

    /**
     * 主机简要描述（displayName(ip:port)），用于结果与异常提示
     */
    public String describe(HostServerConfig host) {
        String name = host.getDisplayName() == null ? "" : host.getDisplayName();
        return name + "(" + host.getIp() + ":" + host.getPort() + ")";
    }

    private String describeCandidates(List<HostServerConfig> hosts) {
        if (hosts.isEmpty()) {
            return Messages.get("mcp.host.none");
        }
        return hosts.stream()
                .limit(20)
                .map(h -> (h.getDisplayName() == null ? "?" : h.getDisplayName())
                        + "[" + h.getIp() + ":" + h.getPort() + ":" + h.getUsername() + "]")
                .collect(Collectors.joining(", "));
    }
}
