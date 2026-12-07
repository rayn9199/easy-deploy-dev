package com.easy.deploy.ui.component.menu.host;

import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.core.reader.beans.config.EasyHostHookConfig;
import com.easy.deploy.core.reader.manager.db.HostDAO;
import com.easy.deploy.core.reader.manager.db.HostHookDAO;
import javafx.scene.control.Alert;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 主机钩子配置（easy_host_hook 表）的持久化
 */
class HostHookConfigStore {
    private static final Logger log = LoggerFactory.getLogger(HostHookConfigStore.class);

    /**
     * 加载主机的钩子配置，未配置或查询失败返回null
     */
    EasyHostHookConfig loadHookConfig(int hostId) {
        HostHookDAO hostHookDAO = getHostHookDAO();
        if (hostHookDAO == null || hostId <= 0) {
            return null;
        }
        try {
            return hostHookDAO.findByHostId(hostId);
        } catch (Exception e) {
            log.warn(Messages.log("host.log.loadHookFailed"), hostId, e);
            return null;
        }
    }

    /**
     * 保存主机的钩子配置到 easy_host_hook 表
     */
    void saveHookConfig(int hostId, String preHook, String postHook, String hookTimeout, boolean incrementalSyncEnabled) {
        HostHookDAO hostHookDAO = getHostHookDAO();
        if (hostHookDAO == null || hostId <= 0) {
            log.warn(Messages.log("host.log.hookNotSaved"), hostId);
            return;
        }
        try {
            EasyHostHookConfig hookConfig = new EasyHostHookConfig(hostId);
            hookConfig.setPreHook(preHook != null && !preHook.trim().isEmpty() ? preHook.trim() : null);
            hookConfig.setPostHook(postHook != null && !postHook.trim().isEmpty() ? postHook.trim() : null);
            int timeout = EasyHostHookConfig.DEFAULT_TIMEOUT_SECONDS;
            if (hookTimeout != null && !hookTimeout.trim().isEmpty()) {
                timeout = Integer.parseInt(hookTimeout.trim());
            }
            hookConfig.setHookTimeoutSeconds(timeout);
            hookConfig.setIncrementalSyncEnabled(incrementalSyncEnabled);
            hostHookDAO.saveOrUpdate(hookConfig);
        } catch (Exception e) {
            log.error(Messages.log("host.log.saveHookFailed"), hostId, e);
            EasyHostSettingMenu.showAlert(Alert.AlertType.ERROR, Messages.get("host.save.title"), Messages.get("host.save.hookFailed", e.getMessage()));
        }
    }

    /**
     * 删除主机的钩子配置
     */
    void deleteHookConfig(int hostId) {
        HostHookDAO hostHookDAO = getHostHookDAO();
        if (hostHookDAO == null || hostId <= 0) {
            return;
        }
        try {
            hostHookDAO.deleteByHostId(hostId);
        } catch (Exception e) {
            log.warn(Messages.log("host.log.deleteHookFailed"), hostId, e);
        }
    }

    /**
     * 新增主机后回查主机ID
     */
    int findHostId(String env, String ip, String username) {
        try {
            HostDAO hostDAO = com.easy.deploy.util.SpringContextUtil.getBean(HostDAO.class);
            Integer id = hostDAO.findIdByEnvIpUsername(env, ip, username);
            return id != null ? id : -1;
        } catch (Exception e) {
            log.error(Messages.log("host.log.findHostIdFailed"), env, ip, e);
            return -1;
        }
    }

    /**
     * 获取HostHookDAO实例
     */
    private HostHookDAO getHostHookDAO() {
        try {
            return com.easy.deploy.util.SpringContextUtil.getBean(HostHookDAO.class);
        } catch (Exception e) {
            log.error(Messages.log("host.log.hookDaoUnavailable"), e);
            return null;
        }
    }
}
