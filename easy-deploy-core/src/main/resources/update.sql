-- EasyDeploy v1.0 升级脚本
-- 新增主机钩子配置表：部署前置/后置钩子、钩子超时时间、增量同步开关
-- 独立于 easy_host 表，不改动旧表结构；语句幂等，可重复执行
CREATE TABLE IF NOT EXISTS easy_host_hook (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    host_id INTEGER NOT NULL,
    pre_hook TEXT,
    post_hook TEXT,
    hook_timeout_seconds INTEGER DEFAULT 120,
    incremental_sync_enabled INTEGER DEFAULT 1
);
CREATE UNIQUE INDEX IF NOT EXISTS idx_host_hook_host_id ON easy_host_hook(host_id);
