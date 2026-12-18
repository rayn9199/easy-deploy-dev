package com.easy.deploy.core.deploy.manager.backup;

import com.easy.deploy.config.DeployProperties;
import com.easy.deploy.core.deploy.channel.RemoteOperations;
import com.easy.deploy.core.deploy.channel.RemoteSession;
import com.easy.deploy.core.deploy.channel.RemoteSessionFactory;
import com.easy.deploy.core.i18n.Messages;

import com.easy.deploy.core.deploy.bean.EasyBackupFile;
import com.easy.deploy.core.deploy.bean.EasyBackupTask;
import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.easy.deploy.core.reader.manager.db.DBManager;
import com.easy.deploy.core.ssh.EasySshClient;
import com.easy.deploy.core.ssh.EasySshExecResult;
import com.easy.deploy.core.util.LocalUserResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 备份管理器
 * Spring Bean管理
 *
 * 备份/回滚经统一远程通道（RemoteSessionFactory：SFTP直连/跳板或Agent），
 * 支持部分文件回滚、新增文件回滚删除、备份保留策略清理。
 */
@Service
public class EasyBackupManager {

    private static final Logger log = LoggerFactory.getLogger(EasyBackupManager.class);

    private DBManager dbManager;

    private RemoteSessionFactory channelFactory;

    private DeployProperties deployProperties;

    private static EasyBackupManager manager;

    // 无参构造函数，用于Spring初始化
    public EasyBackupManager() {
    }

    // 通过setter注入DBManager
    @Autowired
    public void setDbManager(DBManager dbManager) {
        this.dbManager = dbManager;
        manager = this;
    }

    @Autowired
    public void setChannelFactory(RemoteSessionFactory channelFactory) {
        this.channelFactory = channelFactory;
    }

    @Autowired
    public void setDeployProperties(DeployProperties deployProperties) {
        this.deployProperties = deployProperties;
    }

    /**
     * @deprecated 使用Spring依赖注入代替
     */
    @Deprecated
    public static EasyBackupManager getInstance() {
        if (manager == null) {
            // 尝试从Spring上下文获取实例
            try {
                manager = com.easy.deploy.util.SpringContextUtil.getBean(EasyBackupManager.class);
            } catch (Exception e) {
                log.error(Messages.log("core.backup.log.noManagerBean"), e);
            }
        }
        return manager;
    }

    /**
     * 确保DBManager已初始化
     */
    private void ensureDbManagerInitialized() {
        if (dbManager == null) {
            try {
                dbManager = com.easy.deploy.util.SpringContextUtil.getBean(DBManager.class);
            } catch (Exception e) {
                log.error(Messages.log("core.backup.log.noDbManager"), e);
                throw new RuntimeException(Messages.get("core.backup.dbNotReady"), e);
            }
        }
    }

    /**
     * 创建备份任务
     * 通过 JDBC 自增键回取ID（last_insert_rowid() 依赖同一连接，池化/非池化数据源下都不可靠）
     */
    public String createBackupTask(String hostIp, String hostPort, String hostUsername) {
        ensureDbManagerInitialized();
        synchronized (this) {
            try {
                long time = Calendar.getInstance().getTime().getTime();
                String operatorUsername = LocalUserResolver.resolve("unknown");
                String sql = "INSERT INTO easy_backup_task(host_ip, host_port, host_username, operator_username, backup_time) VALUES (?, ?, ?, ?, ?) ";
                return dbManager.getJdbcTemplate().execute((org.springframework.jdbc.core.ConnectionCallback<String>) con -> {
                    try (java.sql.PreparedStatement ps = con.prepareStatement(sql, java.sql.Statement.RETURN_GENERATED_KEYS)) {
                        ps.setString(1, hostIp);
                        ps.setString(2, hostPort);
                        ps.setString(3, hostUsername);
                        ps.setString(4, operatorUsername);
                        ps.setString(5, String.valueOf(time));
                        ps.executeUpdate();
                        try (java.sql.ResultSet rs = ps.getGeneratedKeys()) {
                            return rs.next() ? rs.getString(1) : null;
                        }
                    }
                });
            } catch (Exception e) {
                log.error(Messages.log("core.backup.log.createTaskFailed"), e);
            }
            return null;
        }
    }

    /**
     * 保存备份文件现场信息（远端已存在的文件，回滚时还原）
     */
    public void saveBackupFileInfo(String taskId, String sourcePath, String backupPath) {
        saveBackupFileInfo(taskId, sourcePath, backupPath, false);
    }

    /**
     * 保存备份文件现场信息
     *
     * @param isNew 部署时远端本不存在的文件：无现场可备份，回滚时应删除该文件
     */
    public void saveBackupFileInfo(String taskId, String sourcePath, String backupPath, boolean isNew) {
        try {
            recordBackupFile(taskId, sourcePath, backupPath, isNew);
        } catch (Exception e) {
            log.error(Messages.log("core.backup.log.saveFilesFailed"), e);
        }
    }

    /** Scoped deployments must stop before overwriting a file if its ledger entry failed. */
    public void recordBackupFile(String taskId, String sourcePath, String backupPath, boolean isNew) {
        ensureDbManagerInitialized();
        String sql = "INSERT INTO easy_backup_file_list(abs_source_path, abs_backup_path, task_id, backup_time, is_new) VALUES (?, ?, ?, ?, ?)";
        int rows = dbManager.updateWithParams(sql, sourcePath, backupPath, taskId,
                String.valueOf(System.currentTimeMillis()), isNew ? 1 : 0);
        if (rows != 1) throw new IllegalStateException("Backup record unavailable");
    }

    /**
     * 查询所有的备份记录
     */
    public List<EasyBackupTask> queryAllTaskInfo() {
        return queryTaskInfoByUser(null); // 查询所有用户的备份记录
    }

    /**
     * 根据本机操作人查询备份记录
     * @param operatorUsername 本机操作人，如果为null则查询所有操作人的记录
     */
    public List<EasyBackupTask> queryTaskInfoByUser(String operatorUsername) {
        ensureDbManagerInitialized();
        List<EasyBackupTask> backupList = new ArrayList<>();
        boolean filterByUser = operatorUsername != null && !operatorUsername.isEmpty();
        String querySql = "select t.id, t.backup_time task_backup_time, t.host_ip, t.host_port, t.host_username, h.display_name," +
                "       f.abs_source_path, f.abs_backup_path, f.backup_time file_backup_time, f.is_new  from easy_backup_task t" +
                "    left join easy_backup_file_list f on t.id = f.task_id" +
                "    left join easy_host h on t.host_ip=h.ip and t.host_port=h.port and t.host_username=h.username" +
                (filterByUser ? "    where t.operator_username = ?" : "") +
                "    order by t.id desc,f.backup_time desc";
        try {
            List<Map<String, Object>> results = filterByUser
                    ? dbManager.query(querySql, operatorUsername)
                    : dbManager.query(querySql, new Object[]{});
            EasyBackupTask task = null;
            for (Map<String, Object> row : results) {
                String taskId = String.valueOf(row.get("id"));

                // 检查是否是新任务
                if (task == null || !taskId.equals(task.getTaskId())) {
                    task = new EasyBackupTask();
                    task.setTaskId(taskId);
                    task.setBackupTime(String.valueOf(row.get("task_backup_time")));
                    task.setHostInfo(new HostServerConfig());
                    task.setBackupFileList(new ArrayList<>());

                    HostServerConfig hostInfo = task.getHostInfo();
                    hostInfo.setIp(String.valueOf(row.get("host_ip")));
                    hostInfo.setPort(String.valueOf(row.get("host_port")));
                    hostInfo.setUsername(String.valueOf(row.get("host_username")));
                    hostInfo.setDisplayName(String.valueOf(row.get("display_name")));

                    backupList.add(task);
                }

                // 添加备份文件信息
                String absSourcePath = (String) row.get("abs_source_path");
                if (absSourcePath != null) {
                    List<EasyBackupFile> backupFileList = task.getBackupFileList();
                    EasyBackupFile backupFile = new EasyBackupFile();
                    backupFile.setSourcePath(absSourcePath);
                    backupFile.setBackupPath((String) row.get("abs_backup_path"));
                    backupFile.setBackupTime((String) row.get("file_backup_time"));
                    Object isNew = row.get("is_new");
                    backupFile.setNew(isNew != null && !"0".equals(String.valueOf(isNew)) && !"null".equals(String.valueOf(isNew)));
                    backupFileList.add(backupFile);
                }
            }
        } catch (Exception e) {
            log.error(Messages.log("core.backup.log.queryTaskFailed"), e);
        }
        return backupList;
    }

    /**
     * 备份恢复（整个任务）
     */
    public RestoreResult restore(String taskId) {
        return restore(taskId, null);
    }

    /**
     * 备份恢复
     *
     * @param fileFilter 需要回滚的文件（abs_source_path），为null或空表示整个任务回滚
     */
    public RestoreResult restore(String taskId, List<String> fileFilter) {
        return restore(taskId, fileFilter, false, null);
    }

    /**
     * 备份恢复
     *
     * @param fileFilter       需要回滚的文件（abs_source_path），为null或空表示整个任务回滚
     * @param backupBeforeRestore 回滚前是否为覆盖文件创建新的备份任务
     * @param progress         逐文件进度回调（可为null），回调在后台线程触发
     */
    public RestoreResult restore(String taskId, List<String> fileFilter, boolean backupBeforeRestore,
                                 java.util.function.Consumer<String> progress) {
        ensureDbManagerInitialized();
        String queryTaskSql = "select t.host_ip, t.host_port, t.host_username, h.display_name, h.password, " +
                "h.auth_type, h.private_key_path, h.passphrase, h.server_base_dir, h.backup_dir, " +
                "h.allow_legacy_rsa_host_key, h.jump_allow_legacy_rsa_host_key, " +
                "h.channel_type, h.jump_host, h.jump_port, h.jump_username, h.jump_auth_type, h.jump_password, " +
                "h.jump_private_key_path, h.jump_passphrase, h.agent_relay_url, h.agent_id, h.agent_token " +
                "from easy_backup_task t left join easy_host h on t.host_ip=h.ip and t.host_port=h.port and t.host_username=h.username " +
                "where t.id=? order by t.backup_time desc";
        String sql = "select abs_source_path, abs_backup_path, backup_time, is_new from easy_backup_file_list where task_id=?";
        try {
            HostServerConfig host = queryHostForTask(queryTaskSql, taskId);
            if (host == null) {
                throw new RuntimeException(Messages.get("core.backup.notFound", taskId));
            }
            if (host.getIp() == null) {
                throw new RuntimeException(Messages.get("core.backup.hostMissing", taskId));
            }

            // 查询备份文件列表
            List<Map<String, Object>> fileResults = dbManager.query(sql, taskId);
            List<EasyBackupFile> easyBackupFileList = new ArrayList<>();

            for (Map<String, Object> row : fileResults) {
                String sourcePath = (String) row.get("abs_source_path");
                if (fileFilter != null && !fileFilter.isEmpty() && !fileFilter.contains(sourcePath)) {
                    continue;
                }
                EasyBackupFile backupFile = new EasyBackupFile(sourcePath, (String) row.get("abs_backup_path"));
                backupFile.setBackupTime((String) row.get("backup_time"));
                Object isNew = row.get("is_new");
                backupFile.setNew(isNew != null && !"0".equals(String.valueOf(isNew)));
                easyBackupFileList.add(backupFile);
            }

            if (backupBeforeRestore) {
                createPreRollbackBackup(host, easyBackupFileList);
            }

            return fileRestore(host, easyBackupFileList, progress);
        } catch (Exception e) {
            log.error(Messages.log("core.backup.log.restoreFailed"), e);
            return new RestoreResult(false, e.getMessage(), new ArrayList<>(), new ArrayList<>());
        }
    }

    /**
     * 回滚前把远端当前现场（将被覆盖的文件）另存为新的备份任务，失败尽力而为只记日志。
     */
    private void createPreRollbackBackup(HostServerConfig host, List<EasyBackupFile> files) {
        List<EasyBackupFile> overwriteFiles = files.stream()
                .filter(file -> !file.isNew())
                .collect(java.util.stream.Collectors.toList());
        if (overwriteFiles.isEmpty()) {
            return;
        }
        String newTaskId = createBackupTask(host.getIp(), host.getPort(), host.getUsername());
        if (newTaskId == null) {
            log.warn(Messages.log("core.backup.log.preRollbackBackupFailed"), "task creation failed");
            return;
        }
        String newBackupDir = host.getBackupDir() + "/" + LocalUserResolver.resolve("unknown") + "/"
                + new java.text.SimpleDateFormat("yyyy-MM-dd/HHmmssSSS").format(new java.util.Date());
        RemoteSession session = null;
        RemoteOperations ops = null;
        try {
            session = channelFactory.open(host);
            ops = session.newChannel();
            for (EasyBackupFile file : overwriteFiles) {
                String sourcePath = file.getSourcePath();
                String newBackupPath = newBackupDir + "/" + sourcePath.substring(
                        host.getBaseDir() != null && sourcePath.startsWith(host.getBaseDir() + "/")
                                ? host.getBaseDir().length() + 1 : 0);
                try {
                    ops.ensureParentDir(newBackupPath);
                    String command = "cp -p " + EasySshClient.escapeShellArg(sourcePath)
                            + " " + EasySshClient.escapeShellArg(newBackupPath);
                    EasySshExecResult result = session.exec(command, 60000);
                    if (result.getExitCode() == 0) {
                        saveBackupFileInfo(newTaskId, sourcePath, newBackupPath, false);
                    } else {
                        log.warn(Messages.log("core.backup.log.preRollbackBackupFailed"),
                                sourcePath + " exit=" + result.getExitCode());
                    }
                } catch (Exception e) {
                    log.warn(Messages.log("core.backup.log.preRollbackBackupFailed"), sourcePath, e);
                }
            }
        } catch (Exception e) {
            log.warn(Messages.log("core.backup.log.preRollbackBackupFailed"), e.getMessage(), e);
        } finally {
            if (ops != null) {
                ops.close();
            }
            if (session != null) {
                session.close();
            }
        }
    }

    /**
     * 查询备份任务对应的主机配置（含认证信息），任务不存在返回null，主机配置已删除时返回的config ip为null
     */
    private HostServerConfig queryHostForTask(String queryTaskSql, String taskId) {
        List<Map<String, Object>> taskResults = dbManager.query(queryTaskSql, taskId);
        if (taskResults.isEmpty()) {
            return null;
        }
        HostServerConfig host = new HostServerConfig();
        for (Map<String, Object> row : taskResults) {
            host.setIp((String) row.get("host_ip"));
            host.setPort((String) row.get("host_port"));
            host.setUsername((String) row.get("host_username"));
            host.setPassword((String) row.get("password"));
            host.setDisplayName((String) row.get("display_name"));
            host.setAuthType((String) row.get("auth_type"));
            host.setPrivateKeyPath((String) row.get("private_key_path"));
            host.setPassphrase((String) row.get("passphrase"));
            host.setChannelType((String) row.get("channel_type"));
            host.setAllowLegacyRsaHostKey(Integer.valueOf(1).equals(row.get("allow_legacy_rsa_host_key")));
            host.setJumpAllowLegacyRsaHostKey(Integer.valueOf(1).equals(row.get("jump_allow_legacy_rsa_host_key")));
            host.setJumpHost((String) row.get("jump_host"));
            host.setJumpPort((String) row.get("jump_port"));
            host.setJumpUsername((String) row.get("jump_username"));
            host.setJumpAuthType((String) row.get("jump_auth_type"));
            host.setJumpPassword((String) row.get("jump_password"));
            host.setJumpPrivateKeyPath((String) row.get("jump_private_key_path"));
            host.setJumpPassphrase((String) row.get("jump_passphrase"));
            host.setAgentRelayUrl((String) row.get("agent_relay_url"));
            host.setAgentId((String) row.get("agent_id"));
            host.setAgentToken((String) row.get("agent_token"));
            String baseDir = (String) row.get("server_base_dir");
            String backupDir = (String) row.get("backup_dir");
            String username = host.getUsername();
            if (baseDir != null) {
                baseDir = baseDir.replace("${hostUser}", username != null ? username : "");
            }
            if (backupDir != null) {
                backupDir = backupDir.replace("${hostUser}", username != null ? username : "");
            }
            host.setBaseDir(baseDir);
            host.setBackupDir(backupDir);
        }
        return host;
    }

    /**
     * 恢复结果类
     */
    public static class RestoreResult {
        private final boolean success;
        private final String message;
        private final List<String> failedFiles;
        private final List<String> successFiles;
        private final Map<String, String> failedReasons;

        public RestoreResult(boolean success, String message, List<String> failedFiles, List<String> successFiles) {
            this(success, message, failedFiles, successFiles, new LinkedHashMap<>());
        }

        public RestoreResult(boolean success, String message, List<String> failedFiles, List<String> successFiles,
                             Map<String, String> failedReasons) {
            this.success = success;
            this.message = message;
            this.failedFiles = failedFiles;
            this.successFiles = successFiles;
            this.failedReasons = failedReasons;
        }

        public boolean isSuccess() { return success; }
        public String getMessage() { return message; }
        public List<String> getFailedFiles() { return failedFiles; }
        public List<String> getSuccessFiles() { return successFiles; }
        /** 失败文件的逐条原因（key为文件路径），未记录原因时返回null */
        public Map<String, String> getFailedReasons() { return failedReasons; }
        public String reasonOf(String file) {
            return failedReasons != null ? failedReasons.get(file) : null;
        }
    }

    /**
     * 恢复备份：远端已存在的文件用备份还原（cp），部署时新增的文件直接删除（rm）
     */
    public RestoreResult fileRestore(HostServerConfig host, List<EasyBackupFile> easyBackupFileList) {
        return fileRestore(host, easyBackupFileList, null);
    }

    /**
     * 恢复备份：远端已存在的文件用备份还原（cp），部署时新增的文件直接删除（rm）
     *
     * @param progress 逐文件进度回调（可为null），回调在后台线程触发，参数为当前处理的文件路径
     */
    public RestoreResult fileRestore(HostServerConfig host, List<EasyBackupFile> easyBackupFileList,
                                     java.util.function.Consumer<String> progress) {
        return fileRestore(host, easyBackupFileList, progress, false);
    }

    public RestoreResult fileRestore(HostServerConfig host, List<EasyBackupFile> easyBackupFileList,
                                     java.util.function.Consumer<String> progress, boolean verifyPaths) {
        String displayName = host.getDisplayName() != null ? host.getDisplayName() : host.getIp();
        log.info(Messages.log("core.backup.log.restoreStart"), displayName, host.getIp());

        int successCount = 0;
        int totalCount = easyBackupFileList.size();
        List<String> failedFiles = new ArrayList<>();
        List<String> successFiles = new ArrayList<>();
        Map<String, String> failedReasons = new LinkedHashMap<>();

        RemoteSession session = null;
        RemoteOperations ops = null;
        try {
            session = channelFactory.open(host);
            ops = session.newChannel();

            for (EasyBackupFile backupFile : easyBackupFileList) {
                String sourcePath = backupFile.getSourcePath();
                String backupPath = backupFile.getBackupPath();
                if (progress != null) {
                    progress.accept(sourcePath);
                }

                log.info(Messages.log("core.backup.log.restoringFile"), sourcePath, backupPath);

                // 验证路径安全性，防止路径遍历攻击
                if (!isValidPath(sourcePath) || !isValidPath(backupPath)) {
                    log.error(Messages.log("core.backup.log.unsafePath"), sourcePath, backupPath);
                    failedFiles.add(sourcePath);
                    failedReasons.put(sourcePath, Messages.get("core.backup.restoreReason.unsafePath"));
                    continue;
                }

                if (verifyPaths) {
                    ops.verifyPath(sourcePath, false);
                    if (!backupFile.isNew()) {
                        ops.verifyPath(backupPath, false);
                    }
                }
                if (backupFile.isNew()) {
                    // 部署时新增的文件：回滚即删除
                    EasySshExecResult rm = session.exec(
                            "rm -f " + EasySshClient.escapeShellArg(sourcePath), 30000);
                    if (rm.getExitCode() == 0) {
                        log.info(Messages.log("core.backup.log.newFileDeleted"), sourcePath);
                        successCount++;
                        successFiles.add(sourcePath);
                    } else {
                        log.error(Messages.log("core.backup.log.fileRestoreFailed"), sourcePath, rm.getExitCode());
                        failedFiles.add(sourcePath);
                        failedReasons.put(sourcePath, "rm exit=" + rm.getExitCode());
                    }
                    continue;
                }

                // 检查备份文件是否存在
                if (!ops.stat(backupPath).exists()) {
                    log.warn(Messages.log("core.backup.log.fileMissing"), backupPath);
                    failedFiles.add(sourcePath);
                    failedReasons.put(sourcePath, Messages.get("core.backup.restoreReason.backupMissing"));
                    continue;
                }

                // 确保目标目录存在
                if (verifyPaths) ops.mkdirs(sourcePath.substring(0, sourcePath.lastIndexOf('/')));
                else ops.ensureParentDir(sourcePath);

                // 执行文件复制操作：将备份文件复制到原位置（等待结束并检查退出码）
                String command = "cp -p " + EasySshClient.escapeShellArg(backupPath)
                        + " " + EasySshClient.escapeShellArg(sourcePath);
                EasySshExecResult result = session.exec(command, 60000);

                if (result.getExitCode() == 0) {
                    log.info(Messages.log("core.backup.log.fileRestored"), sourcePath, backupPath);
                    successCount++;
                    successFiles.add(sourcePath);
                } else {
                    log.error(Messages.log("core.backup.log.fileRestoreFailed"), sourcePath, result.getExitCode());
                    failedFiles.add(sourcePath);
                    failedReasons.put(sourcePath, "cp exit=" + result.getExitCode());
                }
            }

            // 输出最终恢复结果
            log.info(Messages.log("core.backup.log.restoreDone"), displayName, host.getIp());
            log.info(Messages.log("core.backup.log.restoreStats"),
                     totalCount, successCount, totalCount - successCount);

            boolean hasFailures = !failedFiles.isEmpty();
            String message = hasFailures ?
                Messages.get("core.backup.restorePartial", failedFiles.size(), totalCount) :
                Messages.get("core.backup.restoreAllOk");

            if (hasFailures) {
                log.warn(Messages.log("core.backup.log.failedList"));
                for (String failedFile : failedFiles) {
                    log.warn("  - {}", failedFile);
                }
            } else {
                log.info(Messages.log("core.backup.log.succeededList"));
                for (String successFile : successFiles) {
                    log.info("  - {}", successFile);
                }
                log.info(Messages.log("core.backup.log.allRestored"), successCount);
            }

            return new RestoreResult(!hasFailures, message, failedFiles, successFiles, failedReasons);

        } catch (Exception e) {
            log.error(Messages.log("core.backup.log.restoreError"), e.getMessage(), e);
            List<String> allFailed = easyBackupFileList.stream()
                    .map(EasyBackupFile::getSourcePath)
                    .collect(java.util.stream.Collectors.toList());
            Map<String, String> reasons = new LinkedHashMap<>();
            for (String path : allFailed) {
                reasons.put(path, e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName());
            }
            return new RestoreResult(false, Messages.get("core.backup.restoreFailed", e.getMessage()),
                    allFailed, new ArrayList<>(), reasons);
        } finally {
            if (ops != null) {
                ops.close();
            }
            if (session != null) {
                session.close();
            }
        }
    }

    /**
     * 验证路径是否合法，防止路径遍历攻击
     */
    private boolean isValidPath(String path) {
        return path != null && !path.contains("..");
    }

    /**
     * 删除备份任务：同时删除远端备份目录（尽力而为，失败不阻断DB清理）
     */
    public void deleteBackup(String taskId) {
        ensureDbManagerInitialized();
        try {
            deleteRemoteBackupDir(taskId);
        } catch (Exception e) {
            log.warn(Messages.log("core.backup.log.remoteBackupDeleteFailed"), e.getMessage());
        }
        try {
            // 先删除备份文件记录
            String deleteFilesSql = "DELETE FROM easy_backup_file_list WHERE task_id = ?";
            dbManager.updateWithParams(deleteFilesSql, taskId);

            // 再删除备份任务记录
            String deleteTaskSql = "DELETE FROM easy_backup_task WHERE id = ?";
            dbManager.updateWithParams(deleteTaskSql, taskId);
        } catch (Exception e) {
            log.error(Messages.log("core.backup.log.deleteTaskFailed"), e);
            throw new RuntimeException(Messages.get("core.backup.deleteTaskFailed"), e);
        }
    }

    /**
     * 删除任务对应的远端备份目录
     */
    private void deleteRemoteBackupDir(String taskId) {
        List<Map<String, Object>> files = dbManager.query(
                "select abs_source_path, abs_backup_path from easy_backup_file_list where task_id=? limit 1", taskId);
        if (files.isEmpty()) {
            return;
        }
        HostServerConfig host = queryHostForTask(
                "select t.host_ip, t.host_port, t.host_username, h.display_name, h.password, " +
                "h.auth_type, h.private_key_path, h.passphrase, h.server_base_dir, h.backup_dir, " +
                "h.allow_legacy_rsa_host_key, h.jump_allow_legacy_rsa_host_key, " +
                "h.channel_type, h.jump_host, h.jump_port, h.jump_username, h.jump_auth_type, h.jump_password, " +
                "h.jump_private_key_path, h.jump_passphrase, h.agent_relay_url, h.agent_id, h.agent_token " +
                "from easy_backup_task t left join easy_host h on t.host_ip=h.ip and t.host_port=h.port and t.host_username=h.username " +
                "where t.id=?", taskId);
        if (host == null || host.getIp() == null || host.getBackupDir() == null) {
            return;
        }
        String sourcePath = (String) files.get(0).get("abs_source_path");
        String backupPath = (String) files.get(0).get("abs_backup_path");
        String backupRoot = resolveTaskBackupRoot(host, sourcePath, backupPath);
        if (backupRoot == null) {
            log.warn(Messages.log("core.backup.log.backupRootUnresolved"), taskId);
            return;
        }
        RemoteSession session = null;
        try {
            session = channelFactory.open(host);
            EasySshExecResult result = session.exec(
                    "rm -rf " + EasySshClient.escapeShellArg(backupRoot), 60000);
            if (result.getExitCode() == 0) {
                log.info(Messages.log("core.backup.log.remoteBackupDeleted"), backupRoot);
            } else {
                log.warn(Messages.log("core.backup.log.remoteBackupDeleteFailed"), result.getStderr());
            }
        } finally {
            if (session != null) {
                session.close();
            }
        }
    }

    /**
     * 由文件记录推算任务备份根目录，并做安全校验（必须位于该主机的备份根目录之下）
     */
    private String resolveTaskBackupRoot(HostServerConfig host, String sourcePath, String backupPath) {
        String baseDir = host.getBaseDir();
        String backupDir = host.getBackupDir();
        if (baseDir == null || backupDir == null || sourcePath == null || backupPath == null) {
            return null;
        }
        if (!sourcePath.startsWith(baseDir + "/") || !isValidPath(backupPath)) {
            return null;
        }
        String relative = sourcePath.substring(baseDir.length());
        if (!backupPath.endsWith(relative)) {
            return null;
        }
        String root = backupPath.substring(0, backupPath.length() - relative.length());
        if (!root.startsWith(backupDir + "/")) {
            return null;
        }
        return root;
    }

    /**
     * 按保留策略清理过期备份：超过 retentionDays 天且超出 keepMinCount 最新数量的任务被删除
     * （远端备份目录与DB记录一并删除）。失败只记日志，不影响调用方。
     */
    public void cleanExpiredBackups() {
        ensureDbManagerInitialized();
        int retentionDays = deployProperties != null ? deployProperties.getBackupRetentionDays() : 30;
        int keepMinCount = deployProperties != null ? deployProperties.getBackupKeepMinCount() : 10;
        if (retentionDays <= 0) {
            return;
        }
        try {
            List<Map<String, Object>> rows = dbManager.query(
                    "select id, host_ip, host_port, host_username, backup_time from easy_backup_task order by id desc", new Object[]{});
            // 按主机分组（保持id倒序）
            Map<String, List<Map<String, Object>>> byHost = new LinkedHashMap<>();
            for (Map<String, Object> row : rows) {
                String key = row.get("host_ip") + ":" + row.get("host_port") + ":" + row.get("host_username");
                byHost.computeIfAbsent(key, k -> new ArrayList<>()).add(row);
            }
            long cutoff = System.currentTimeMillis() - retentionDays * 24L * 3600 * 1000;
            int removed = 0;
            for (List<Map<String, Object>> hostTasks : byHost.values()) {
                for (int i = 0; i < hostTasks.size(); i++) {
                    if (i < keepMinCount) {
                        continue;
                    }
                    long backupTime;
                    try {
                        backupTime = Long.parseLong(String.valueOf(hostTasks.get(i).get("backup_time")));
                    } catch (NumberFormatException e) {
                        continue;
                    }
                    if (backupTime < cutoff) {
                        deleteBackup(String.valueOf(hostTasks.get(i).get("id")));
                        removed++;
                    }
                }
            }
            if (removed > 0) {
                log.info(Messages.log("core.backup.log.cleanDone"), removed);
            }
        } catch (Exception e) {
            log.warn(Messages.log("core.backup.log.cleanFailed"), e.getMessage());
        }
    }

}
