package com.easy.deploy.mcp.audit;

import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.core.reader.manager.db.DBManager;
import com.easy.deploy.mcp.support.EasyMcpJson;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.function.Supplier;

/**
 * MCP 审计日志服务
 * 每次工具调用记录：工具名、参数摘要、结果摘要、成功与否、耗时、时间戳
 * 落库到 SQLite 表 easy_mcp_audit_log
 */
@Service
public class EasyMcpAuditService {

    private static final Logger log = LoggerFactory.getLogger(EasyMcpAuditService.class);

    private static final String CREATE_TABLE_SQL =
            "CREATE TABLE IF NOT EXISTS easy_mcp_audit_log (" +
            "id INTEGER PRIMARY KEY AUTOINCREMENT," +
            "tool_name TEXT NOT NULL," +
            "params_summary TEXT," +
            "result_summary TEXT," +
            "success INTEGER NOT NULL DEFAULT 0," +
            "cost_ms INTEGER NOT NULL DEFAULT 0," +
            "created_at TEXT NOT NULL" +
            ")";

    private static final String INSERT_SQL =
            "INSERT INTO easy_mcp_audit_log(tool_name, params_summary, result_summary, success, cost_ms, created_at) " +
            "VALUES (?, ?, ?, ?, ?, ?)";

    /**
     * 参数摘要最大长度
     */
    private static final int PARAMS_SUMMARY_MAX = 1000;

    /**
     * 结果摘要最大长度
     */
    private static final int RESULT_SUMMARY_MAX = 500;

    private final DBManager dbManager;

    public EasyMcpAuditService(DBManager dbManager) {
        this.dbManager = dbManager;
    }

    /**
     * 启动时初始化审计表（IF NOT EXISTS，可重复执行）
     */
    @PostConstruct
    public void init() {
        try {
            dbManager.update(CREATE_TABLE_SQL);
            log.info(Messages.log("mcp.audit.log.tableReady"));
        } catch (Exception e) {
            // 审计表创建失败不阻断服务启动，仅在记录时降级为日志
            log.error(Messages.log("mcp.audit.log.tableInitFailed"), e);
        }
    }

    /**
     * 带审计的工具调用包装
     * 统一捕获异常转为 success=false 的结果，保证工具方法不向 MCP 层抛异常
     *
     * @param toolName 工具名
     * @param params   参数摘要（不允许包含密码等敏感信息）
     * @param action   工具业务逻辑，返回结果 Map（由 Spring AI 序列化为 JSON）
     */
    public Map<String, Object> audited(String toolName, Map<String, Object> params,
                                       Supplier<Map<String, Object>> action) {
        long start = System.currentTimeMillis();
        Map<String, Object> result;
        boolean success;
        try {
            result = action.get();
            success = Boolean.TRUE.equals(result.get("success"));
        } catch (Exception e) {
            log.warn(Messages.log("mcp.audit.log.toolFailed"), toolName, e.getMessage());
            result = EasyMcpJson.errorResult(e.getMessage());
            success = false;
        }
        long costMs = System.currentTimeMillis() - start;
        recordQuietly(toolName, params, EasyMcpJson.toJson(result), success, costMs);
        return result;
    }

    /**
     * 写入审计日志，失败仅记录日志不影响工具调用
     */
    public void recordQuietly(String toolName, Map<String, Object> params, String resultJson,
                              boolean success, long costMs) {
        try {
            String paramsSummary = EasyMcpJson.truncate(EasyMcpJson.toJson(params), PARAMS_SUMMARY_MAX);
            String resultSummary = EasyMcpJson.truncate(resultJson, RESULT_SUMMARY_MAX);
            String createdAt = LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);
            dbManager.updateWithParams(INSERT_SQL, toolName, paramsSummary, resultSummary,
                    success ? 1 : 0, costMs, createdAt);
        } catch (Exception e) {
            log.error(Messages.log("mcp.audit.log.writeFailed"), toolName, e);
        }
    }
}
