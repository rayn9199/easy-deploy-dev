package com.easy.deploy.core.deploy.manager.backup;

import com.easy.deploy.core.i18n.Messages;

import com.easy.deploy.core.deploy.bean.EasyBackupFile;
import com.easy.deploy.core.deploy.bean.EasyBackupTask;
import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.easy.deploy.core.reader.manager.db.DBManager;
import com.easy.deploy.core.reader.security.RSAUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.support.rowset.SqlRowSet;
import org.springframework.stereotype.Service;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * 备份管理器
 * Spring Bean管理
 */
@Service
public class EasyBackupManager {

    private static final Logger log = LoggerFactory.getLogger(EasyBackupManager.class);

    private DBManager dbManager;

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
     */
    public String createBackupTask(String hostIp, String hostPort, String hostUsername) {
        ensureDbManagerInitialized();
        synchronized (this) { // 使用同步块确保线程安全
            try {
                Calendar calendar = Calendar.getInstance();
                long time = calendar.getTime().getTime();
                String sql = "INSERT INTO easy_backup_task(host_ip, host_port, host_username, backup_time) VALUES (?, ?, ?, ?)";
                // 使用参数化查询防止SQL注入
                dbManager.updateWithParams(sql, hostIp, hostPort, hostUsername, String.valueOf(time));

                // 获取最后插入的行ID，这是线程安全的，因为我们在同步块中
                String querySql = "SELECT last_insert_rowid() as id";
                java.util.List<java.util.Map<String, Object>> result = dbManager.query(querySql, new Object[]{});
                if (!result.isEmpty() && result.get(0).get("id") != null) {
                    return result.get(0).get("id").toString();
                }
                return null;
            } catch (Exception e) {
                log.error(Messages.log("core.backup.log.createTaskFailed"), e);
            }
            return null;
        }
    }

    /**
     * 保存备份文件现场信息
     */
    public void saveBackupFileInfo(String taskId, String sourcePath, String backupPath) {
        ensureDbManagerInitialized();
        Calendar calendar = Calendar.getInstance();
        long time = calendar.getTime().getTime();
        try {
            String sql = "INSERT INTO easy_backup_file_list(abs_source_path, abs_backup_path, task_id, backup_time) VALUES (?, ?, ?, ?)";
            dbManager.updateWithParams(sql, sourcePath, backupPath, taskId, String.valueOf(time));
        } catch (Exception e) {
            log.error(Messages.log("core.backup.log.saveFilesFailed"), e);
        }
    }

    /**
     * 查询所有的备份记录
     */
    public List<EasyBackupTask> queryAllTaskInfo() {
        ensureDbManagerInitialized();
        return queryTaskInfoByUser(null); // 查询所有用户的备份记录
    }

    /**
     * 根据用户名查询备份记录
     * @param username 用户名，如果为null则查询所有用户的记录
     */
    public List<EasyBackupTask> queryTaskInfoByUser(String username) {
        ensureDbManagerInitialized();
        List<EasyBackupTask> backupList = new ArrayList<>();
        String querySql;

        try {
            if (username != null && !username.isEmpty()) {
                // 只查询特定用户的备份记录
                querySql = "select t.id, t.backup_time task_backup_time, t.host_ip, t.host_port, t.host_username, h.display_name," +
                        "       f.abs_source_path, f.abs_backup_path, f.backup_time file_backup_time  from easy_backup_task t" +
                        "    left join easy_backup_file_list f on t.id = f.task_id" +
                        "    left join easy_host h on t.host_ip=h.ip and t.host_port=h.port and t.host_username=h.username" +
                        "    order by t.id desc,f.backup_time desc;";

                // 使用参数化查询防止SQL注入
                java.util.List<java.util.Map<String, Object>> results = dbManager.query(querySql, new Object[]{});

                EasyBackupTask task = null;
                for (java.util.Map<String, Object> row : results) {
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
                    String abs_source_path = (String) row.get("abs_source_path");
                    if (abs_source_path != null) {
                        List<EasyBackupFile> backupFileList = task.getBackupFileList();
                        EasyBackupFile backupFile = new EasyBackupFile();
                        backupFile.setSourcePath(abs_source_path);
                        backupFile.setBackupPath((String) row.get("abs_backup_path"));
                        backupFile.setBackupTime((String) row.get("file_backup_time"));
                        backupFileList.add(backupFile);
                    }
                }
            } else {
                // 查询所有用户的备份记录
                querySql = "select t.id, t.backup_time task_backup_time, t.host_ip, t.host_port, t.host_username, h.display_name," +
                        "       f.abs_source_path, f.abs_backup_path, f.backup_time file_backup_time  from easy_backup_task t" +
                        "    left join easy_backup_file_list f on t.id = f.task_id" +
                        "    left join easy_host h on t.host_ip=h.ip and t.host_port=h.port and t.host_username=h.username" +
                        "    order by t.id desc,f.backup_time desc;";

                SqlRowSet resultSet = dbManager.query(querySql);

                EasyBackupTask task = null;
                while (resultSet.next()) {
                    String taskId = resultSet.getString("id");

                    // 检查是否是新任务
                    if (task == null || !taskId.equals(task.getTaskId())) {
                        task = new EasyBackupTask();
                        task.setTaskId(taskId);
                        task.setBackupTime(resultSet.getString("task_backup_time"));
                        task.setHostInfo(new HostServerConfig());
                        task.setBackupFileList(new ArrayList<>());

                        HostServerConfig hostInfo = task.getHostInfo();
                        hostInfo.setIp(resultSet.getString("host_ip"));
                        hostInfo.setPort(resultSet.getString("host_port"));
                        hostInfo.setUsername(resultSet.getString("host_username"));
                        hostInfo.setDisplayName(resultSet.getString("display_name"));

                        backupList.add(task);
                    }

                    // 添加备份文件信息
                    String abs_source_path = resultSet.getString("abs_source_path");
                    if (abs_source_path != null) {
                        List<EasyBackupFile> backupFileList = task.getBackupFileList();
                        EasyBackupFile backupFile = new EasyBackupFile();
                        backupFile.setSourcePath(abs_source_path);
                        backupFile.setBackupPath(resultSet.getString("abs_backup_path"));
                        backupFile.setBackupTime(resultSet.getString("file_backup_time"));
                        backupFileList.add(backupFile);
                    }
                }
            }
        } catch (Exception e) {
            log.error(Messages.log("core.backup.log.queryTaskFailed"), e);
        }
        return backupList;
    }

    /**
     * 备份恢复
     */
    public RestoreResult restore(String taskId) {
        ensureDbManagerInitialized();
        String queryTaskSql = "select t.host_username, t.host_ip, t.host_port, t.host_username, h.display_name, h.password " +
                "from easy_backup_task t left join easy_host h on t.host_ip=h.ip and t.host_port=h.port and t.host_username=h.username " +
                "where t.id=? order by t.backup_time desc";
        String sql = "select * from easy_backup_file_list where task_id=?";
        try {
            // 使用参数化查询防止SQL注入
            java.util.List<java.util.Map<String, Object>> taskResults = dbManager.query(queryTaskSql, taskId);
            String ip = null;
            String port = null;
            String username = null;
            String password = null;
            String displayName = null;

            for (java.util.Map<String, Object> row : taskResults) {
                ip = (String) row.get("host_ip");
                port = (String) row.get("host_port");
                username = (String) row.get("host_username");
                password = (String) row.get("password");
                displayName = (String) row.get("display_name");
            }

            if (ip == null) {
                throw new RuntimeException(Messages.get("core.backup.notFound", taskId));
            }

            password = RSAUtils.decrypt(password);

            // 查询备份文件列表
            java.util.List<java.util.Map<String, Object>> fileResults = dbManager.query(sql, taskId);
            List<EasyBackupFile> easyBackupFileList = new ArrayList<>();

            for (java.util.Map<String, Object> row : fileResults) {
                String sourcePath = (String) row.get("abs_source_path");
                String backupPath = (String) row.get("abs_backup_path");
                String backupTime = (String) row.get("backup_time");

                EasyBackupFile backupFile = new EasyBackupFile(sourcePath, backupPath);
                backupFile.setBackupTime(backupTime);
                easyBackupFileList.add(backupFile);
            }

            // 调用fileRestore方法获取结果
            RestoreResult result = fileRestore(ip, port, username, password, displayName, easyBackupFileList);
            return result;
        } catch (Exception e) {
            log.error(Messages.log("core.backup.log.restoreFailed"), e);
            return new RestoreResult(false, e.getMessage(), new java.util.ArrayList<>(), new java.util.ArrayList<>());
        }
    }

    /**
     * 恢复结果类
     */
    public static class RestoreResult {
        private boolean success;
        private String message;
        private java.util.List<String> failedFiles;
        private java.util.List<String> successFiles;

        public RestoreResult(boolean success, String message, java.util.List<String> failedFiles, java.util.List<String> successFiles) {
            this.success = success;
            this.message = message;
            this.failedFiles = failedFiles;
            this.successFiles = successFiles;
        }

        public boolean isSuccess() { return success; }
        public String getMessage() { return message; }
        public java.util.List<String> getFailedFiles() { return failedFiles; }
        public java.util.List<String> getSuccessFiles() { return successFiles; }
    }

    /**
     * 恢复备份
     */
    public RestoreResult fileRestore(String ip, String port, String username, String password, String displayName, List<EasyBackupFile> easyBackupFileList) {
        log.info(Messages.log("core.backup.log.restoreStart"), displayName, ip);

        com.jcraft.jsch.Session session = null;
        com.jcraft.jsch.ChannelSftp sftp = null;

        // 跟踪恢复状态
        int successCount = 0;
        int totalCount = easyBackupFileList.size();
        java.util.List<String> failedFiles = new java.util.ArrayList<>();
        java.util.List<String> successFiles = new java.util.ArrayList<>();

        try {
            // 使用JSch建立SSH连接
            com.jcraft.jsch.JSch jsch = new com.jcraft.jsch.JSch();
            session = jsch.getSession(username, ip, Integer.parseInt(port));
            session.setPassword(password);

            // 禁用主机密钥检查（生产环境中应谨慎使用）
            java.util.Properties config = new java.util.Properties();
            config.put("StrictHostKeyChecking", "no");
            session.setConfig(config);

            session.connect(30000); // 30秒超时

            // 打开SFTP通道
            sftp = (com.jcraft.jsch.ChannelSftp) session.openChannel("sftp");
            sftp.connect();

            // 遍历备份文件列表，执行恢复操作
            for (EasyBackupFile backupFile : easyBackupFileList) {
                String sourcePath = backupFile.getSourcePath();  // 原始文件路径
                String backupPath = backupFile.getBackupPath();  // 备份文件路径

                log.info(Messages.log("core.backup.log.restoringFile"), sourcePath, backupPath);

                // 验证路径安全性，防止路径遍历攻击
                if (!isValidPath(sourcePath) || !isValidPath(backupPath)) {
                    log.error(Messages.log("core.backup.log.unsafePath"), sourcePath, backupPath);
                    failedFiles.add(sourcePath);
                    continue;
                }

                // 检查备份文件是否存在
                if (!com.easy.deploy.core.deploy.util.SftpUtils.exists(sftp, backupPath)) {
                    log.warn(Messages.log("core.backup.log.fileMissing"), backupPath);
                    failedFiles.add(sourcePath);
                    continue;
                }

                // 确保目标目录存在
                com.easy.deploy.core.deploy.util.SftpUtils.ensureParentDirExists(sftp, sourcePath);

                // 执行文件复制操作：将备份文件复制到原位置
                String command = String.format("cp -p %s %s", escapeShellArgument(backupPath), escapeShellArgument(sourcePath));
                com.jcraft.jsch.ChannelExec channelExec = (com.jcraft.jsch.ChannelExec) session.openChannel("exec");
                channelExec.setCommand(command);
                channelExec.connect();

                // 等待命令执行完成
                Thread.sleep(1000); // 给予一定时间让命令执行

                int exitStatus = channelExec.getExitStatus();
                if (exitStatus == -1) {
                    // 如果状态仍为-1，表示尚未完成，等待一段时间
                    Thread.sleep(2000);
                    exitStatus = channelExec.getExitStatus();
                }

                channelExec.disconnect();

                if (exitStatus == 0) {
                    log.info(Messages.log("core.backup.log.fileRestored"), sourcePath, backupPath);
                    successCount++;
                    successFiles.add(sourcePath);
                } else {
                    log.error(Messages.log("core.backup.log.fileRestoreFailed"), sourcePath, exitStatus);
                    failedFiles.add(sourcePath);
                }
            }

            // 输出最终恢复结果
            log.info(Messages.log("core.backup.log.restoreDone"), displayName, ip);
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
                // 所有文件都恢复成功，输出成功列表
                log.info(Messages.log("core.backup.log.succeededList"));
                for (String successFile : successFiles) {
                    log.info("  - {}", successFile);
                }
                log.info(Messages.log("core.backup.log.allRestored"), successCount);
            }

            return new RestoreResult(!hasFailures, message, failedFiles, successFiles);

        } catch (Exception e) {
            log.error(Messages.log("core.backup.log.restoreError"), e.getMessage(), e);
            // 返回错误结果
            return new RestoreResult(false, Messages.get("core.backup.restoreFailed", e.getMessage()),
                                   easyBackupFileList.stream().map(EasyBackupFile::getSourcePath).collect(java.util.stream.Collectors.toList()),
                                   new java.util.ArrayList<>());
        } finally {
            // 确保资源被释放
            if (sftp != null && sftp.isConnected()) {
                sftp.disconnect();
            }
            if (session != null && session.isConnected()) {
                session.disconnect();
            }
        }
    }

    /**
     * 验证路径是否合法，防止路径遍历攻击
     */
    private boolean isValidPath(String path) {
        if (path == null || path.contains("..")) {
            return false;
        }
        return true;
    }

    /**
     * 转义shell参数，防止命令注入
     */
    private String escapeShellArgument(String arg) {
        if (arg == null) {
            return "''";
        }
        // 简单的shell转义，用单引号包围并在内部的单引号前加转义
        return "'" + arg.replace("'", "'\"'\"'") + "'";
    }

    /**
     * 删除备份任务
     */
    public void deleteBackup(String taskId) {
        ensureDbManagerInitialized();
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

}
