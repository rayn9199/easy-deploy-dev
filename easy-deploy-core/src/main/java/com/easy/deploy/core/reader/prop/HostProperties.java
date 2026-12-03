package com.easy.deploy.core.reader.prop;

import com.easy.deploy.core.i18n.Messages;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;

public class HostProperties {

    private static final Logger log = LoggerFactory.getLogger(HostProperties.class);
    public static List<String> hostNameList;
    public static List<String> hostIPList;

    public static List<String> hostUserList;

    public static List<String> hostPwdList;

    public static List<String> hostDeployBaseDirList;

    public static List<String> hostDeployBackupDirList;

    private static Properties prop;

    public static void init() {
        if (prop == null) {
            loadLocalProp();
        }
    }

    private static void loadLocalProp() {
        prop = new Properties();
        InputStream in = MSVNProperties.class.getClassLoader().getResourceAsStream("host.properties");
        try {
            String userDir = System.getProperty("user.dir");
            if(in == null) {
                File configFile = new File(userDir, "host.properties");
                in = Files.newInputStream(configFile.toPath());
            }
            prop.load(in);
            String hostName = prop.getProperty("host.name");
            if(hostName == null || hostName.length() == 0) {
                log.error(Messages.log("data.props.log.hostName"));
                System.exit(0);
            }
            String hostIP = prop.getProperty("host.ip");
            if(hostIP == null || hostIP.length() == 0) {
                log.error(Messages.log("data.props.log.hostIp"));
                System.exit(0);
            }
            String hostUser = prop.getProperty("host.user");
            if(hostUser == null || hostUser.length() == 0) {
                log.error(Messages.log("data.props.log.hostUser"));
                System.exit(0);
            }
            String hostPwd = prop.getProperty("host.pwd");
            if(hostPwd == null || hostPwd.length() == 0) {
                log.error(Messages.log("data.props.log.hostPwd"));
                System.exit(0);
            }
            String hostDeployBaseDir = prop.getProperty("host.deploy.baseDir");
            if(hostDeployBaseDir == null || hostDeployBaseDir.length() == 0) {
                log.error(Messages.log("data.props.log.baseDir"));
                System.exit(0);
            }
            String hostDeployBackupDir = prop.getProperty("host.deploy.backupDir");
            if(hostDeployBackupDir == null || hostDeployBackupDir.length() == 0) {
                log.error(Messages.log("data.props.log.backupDir"));
                System.exit(0);
            }
            hostName = new String(hostName.getBytes(StandardCharsets.ISO_8859_1), "GBK");
            String[] hostNames = hostName.split(",");
            String[] hostIps = hostIP.split(",");
            String[] hostUsers = hostUser.split(",");
            String[] hostPwds = hostPwd.split(",");
            String[] hostDeployBaseDirs = hostDeployBaseDir.split(",");
            String[] hostDeployBackupDirs = hostDeployBackupDir.split(",");
            int length = hostNames.length;
            if (hostIps.length < length || hostUsers.length < length || hostPwds.length < length) {
                log.warn(Messages.log("data.props.log.lengthMismatch"));
            }
            hostNameList = Arrays.asList(hostNames);
            hostIPList = Arrays.asList(hostIps);
            hostUserList = Arrays.asList(hostUsers);
            hostPwdList = Arrays.asList(hostPwds);
            hostDeployBaseDirList = Arrays.asList(hostDeployBaseDirs);
            hostDeployBackupDirList = Arrays.asList(hostDeployBackupDirs);

        } catch (Exception e) {
            log.error(Messages.log("data.props.log.hostLoadFailed"), e);
            System.exit(0);
        }
    }
}
