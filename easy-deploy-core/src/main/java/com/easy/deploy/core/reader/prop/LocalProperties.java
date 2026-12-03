package com.easy.deploy.core.reader.prop;

import com.easy.deploy.core.i18n.Messages;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStreamWriter;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Properties;

public class LocalProperties {
    private static final Logger log = LoggerFactory.getLogger(LocalProperties.class);
    public static String baseDir;
    public static String compilerDir;

    public static String outputCodeDir;

    private static Properties prop;

    public static void init() {
        if (prop == null) {
            loadLocalProp();
        }
    }

    private static void loadLocalProp() {
        prop = new Properties();
        InputStream in = MSVNProperties.class.getClassLoader().getResourceAsStream("local.properties");
        try {
            String userDir = System.getProperty("user.dir");
            if(in == null) {
                File configFile = new File(userDir, "local.properties");
                in = Files.newInputStream(configFile.toPath());
            }
            prop.load(in);
            baseDir = prop.getProperty("baseDir");
            if(baseDir == null || baseDir.length() == 0) {
                log.error(Messages.log("data.props.log.localBaseDir"));
                System.exit(0);
            }
            compilerDir = prop.getProperty("classDir");
            if(compilerDir == null || compilerDir.length() == 0) {
                log.error(Messages.log("data.props.log.compilerDir"));
                System.exit(0);
            }

            String outputDir = prop.getProperty("outputDir");
            if(outputDir == null || outputDir.length() == 0) {
                outputCodeDir = userDir;
            } else {
                outputCodeDir = outputDir;
            }
        } catch (Exception e) {
            log.error(Messages.log("data.props.log.localLoadFailed"), e);
            System.exit(0);
        }
    }

    public static void editProp(String key, String value) {

        prop.setProperty(key, value);
    }

    public static void save() throws IOException {
        try {
            prop.store(new OutputStreamWriter(Files.newOutputStream(Paths.get("local.properties")), "GBK"), "项目目录"); // i18n-ignore: 写入 local.properties 的文件注释
        } catch (IOException e) {
            String userDir = System.getProperty("user.dir");
            prop.store(new OutputStreamWriter(Files.newOutputStream(Paths.get(userDir, "local.properties")), "GBK"), "项目目录"); // i18n-ignore: 写入 local.properties 的文件注释
        }
    }

    public static void editBaseDir(String value) {
        baseDir = value;
        editProp("baseDir", value);
    }

    public static void editCompilerDir(String value) {
        compilerDir = value;
        editProp("classDir", value);
    }

    public static void editOutputDir(String value) {
        outputCodeDir = value;
        editProp("outputDir", value);
    }
}
