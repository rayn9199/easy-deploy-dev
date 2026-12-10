package com.easy.deploy.ui.component.menu.host;

import com.easy.deploy.core.i18n.Messages;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

class EasyHostSettingMenuTest {

    @BeforeEach
    void chinese() {
        Messages.setLocale(Locale.SIMPLIFIED_CHINESE);
    }

    @AfterEach
    void reset() {
        Messages.setLocale(Locale.ENGLISH);
    }

    @Test
    void englishMessages() {
        Messages.setLocale(Locale.ENGLISH);
        assertEquals("Select a group on the left first.", validate(null, "1.2.3.4", "22", "root", "p", "/a", "/b"));
        assertEquals("Replace ${hostUser} in the directories with the actual path.",
                validate("g", "1.2.3.4", "22", "root", "p", "/export/home/${hostUser}", "/b"));
    }

    private static String validate(String env, String ip, String port, String user, String password,
                                   String baseDir, String backupDir) {
        return EasyHostSettingMenu.validateHost(env, ip, port, user, password, baseDir, backupDir);
    }

    @Test
    void validHost() {
        assertNull(validate("test", "120.48.0.135", "22", "root", "secret",
                "/opt/easy-deploy-dev", "/opt/easy-deploy-dev/backup"));
    }

    @Test
    void missingGroupIsReported() {
        // 没有选中分组时，easy_host.env 为 NOT NULL，原来会直接抛异常且界面无提示
        assertEquals("请先在左侧选择一个分组", validate(null, "1.2.3.4", "22", "root", "p", "/a", "/b"));
        assertEquals("请先在左侧选择一个分组", validate(" ", "1.2.3.4", "22", "root", "p", "/a", "/b"));
    }

    @Test
    void requiredFields() {
        assertEquals("请填写服务器IP", validate("g", "", "22", "root", "p", "/a", "/b"));
        assertEquals("请填写正确的服务器端口", validate("g", "1.2.3.4", "", "root", "p", "/a", "/b"));
        assertEquals("服务器端口必须在 1-65535 之间", validate("g", "1.2.3.4", "70000", "root", "p", "/a", "/b"));
        assertEquals("请填写用户名", validate("g", "1.2.3.4", "22", "", "p", "/a", "/b"));
        assertEquals("请填写密码", validate("g", "1.2.3.4", "22", "root", "", "/a", "/b"));
    }

    @Test
    void directories() {
        assertEquals("部署根目录必须是以 / 开头的绝对路径", validate("g", "1.2.3.4", "22", "root", "p", "opt", "/b"));
        assertEquals("备份根目录必须是以 / 开头的绝对路径", validate("g", "1.2.3.4", "22", "root", "p", "/a", ""));
        assertEquals("请把目录中的 ${hostUser} 替换为实际路径",
                validate("g", "1.2.3.4", "22", "root", "p", "/export/home/${hostUser}", "/b"));
    }

    @Test
    void generatedDirectoriesAreValidAndUseActualUsername() {
        String baseDir = HostEditDialog.defaultBaseDir("deploy");
        String backupDir = HostEditDialog.defaultBackupDir("deploy");
        assertEquals("/export/home/deploy", baseDir);
        assertEquals("/export/home/deploy/backup", backupDir);
        assertNull(validate("dev", "10.0.0.12", "22", "deploy", "secret", baseDir, backupDir));
    }

    @Test
    void hookTimeoutMustBePositive() {
        assertNull(HostEditDialog.validateHookTimeout("120"));
        assertEquals("钩子超时必须是大于 0 的整数", HostEditDialog.validateHookTimeout("0"));
        assertEquals("钩子超时必须是大于 0 的整数", HostEditDialog.validateHookTimeout("abc"));
    }
}
