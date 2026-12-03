package com.easy.deploy.core.reader.prop;

import com.easy.deploy.core.i18n.Messages;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.Properties;

public class MSVNProperties {
    private static final Logger log = LoggerFactory.getLogger(MSVNProperties.class);
    public static String repository;
    public static String srcBaseDir = "/branches/dev210118/src/";
    public static String confBaseDir = "/branches/dev210118/conf/";
    public static String libBaseDir = "/branches/dev210118/lib/";
    public static String compilerDir;
    public static String outputDir;
    public static String username;
    public static String password;
    public static Long[] revisions;

    private static Properties prop;

    public static void init() {
        if (prop == null) {
            loadSvnProp();
            loadRevisions();
        }
    }

    private static void loadSvnProp() {
        prop = new Properties();
        InputStream in = MSVNProperties.class.getClassLoader().getResourceAsStream("svn.properties");
        try {
            String userDir = System.getProperty("user.dir");
            if(in == null) {
                File configFile = new File(userDir, "svn.properties");
                in = Files.newInputStream(configFile.toPath());
            }
            prop.load(in);
//            compilerDir = prop.getProperty("classDir");
//            outputDir = prop.getProperty("outputDir");
            username = prop.getProperty("username");
            password = prop.getProperty("password");
        } catch (Exception e) {
            log.error(Messages.log("data.props.log.svnLoadFailed"), e);
            System.exit(0);
        }
    }

    private static void loadRevisions() {
//        InputStream in = MSVNProperties.class.getClassLoader().getResourceAsStream("revisions");
//        if(in == null) {
//            String userDir = System.getProperty("user.dir");
//            File configFile = new File(userDir + "\\revisions");
//            try {
//                in = new FileInputStream(configFile);
//            } catch (FileNotFoundException e) {
//                System.out.println("配置加载失败：revisions");
//                System.exit(0);
//            }
//        }
//        BufferedReader br = new BufferedReader(new InputStreamReader(in));
//        StringBuilder sb = new StringBuilder();
//        try {
//            while(true) {
//                String line = br.readLine();
//                if(line == null) {
//                    break;
//                }
//                sb.append(line);
//            }
//        } catch (Exception e) {
//            System.out.println("加载revisions失败");
//            e.printStackTrace();
//            System.exit(0);
//        }
//        if(sb.length() == 0) {
//            System.out.println("revisions未指定");
//            System.exit(0);
//        }
//        String rawRevisions = sb.toString();
//        String[] rawRevisionArr = rawRevisions.split("[,，\\s*]");
//        List<Long> realRevisions = new ArrayList<>();
//        for (String s : rawRevisionArr) {
//            String realRevision = s.trim();
//            if (realRevision.length() == 0) {
//                continue;
//            }
//            realRevisions.add(Long.parseLong(realRevision));
//        }
//        Collections.sort(realRevisions);
//        revisions = realRevisions.toArray(new Long[0]);
    }
}
