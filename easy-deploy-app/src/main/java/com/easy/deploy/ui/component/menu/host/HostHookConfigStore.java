package com.easy.deploy.ui.component.menu.host;

import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.core.reader.beans.config.EasyHostHookConfig;
import com.easy.deploy.core.reader.manager.db.HostHookDAO;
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
