package com.easy.deploy.core.reader.idea;

import com.easy.deploy.core.reader.beans.idea.EasyIdeaConfig;
import com.easy.deploy.core.reader.beans.idea.EasyModuleConfig;
import com.easy.deploy.core.support.SampleProjects;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class EasyIdeaConfigReaderTest {

    @TempDir
    Path root;

    private String path(String relative) {
        return root.resolve(relative.replace('/', File.separatorChar)).toString();
    }

    private EasyModuleConfig module(EasyIdeaConfig config, String name) {
        return config.getModuleConfigList().stream()
                .filter(m -> name.equals(m.getModuleName()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("missing module " + name));
    }

    @Test
    void ideaOnlyMultiModule() throws Exception {
        SampleProjects.createIdeaMultiModule(root);
        EasyIdeaConfig config = new EasyIdeaConfigReader(null, null)
                .read(root.toString(), Map.of("11", "/jdk/11", "corretto-8", "/jdk/8"));
        assertEquals(2, config.getModuleConfigList().size());

        EasyModuleConfig core = module(config, "core");
        assertEquals(EasyModuleConfig.SOURCE_IDEA, core.getConfigSource());
        assertEquals(List.of(path("core/src")), core.getSourceDirs());
        assertEquals(List.of(path("core/res")), core.getResourceDirs());
        // inherit-compiler-output → <项目 output>/production/<模块名>
        assertEquals(path("out/production/core"), core.getClassOutPutDir());
        // inheritedJdk → 项目 SDK；语言级别取项目级 JDK_1_8
        assertEquals("corretto-8", core.getJdkName());
        assertEquals("8", core.getLanguageLevel());

        EasyModuleConfig app = module(config, "app");
        assertEquals(path("app/build/classes"), app.getClassOutPutDir());
        assertEquals("11", app.getJdkName());
        assertEquals("11", app.getLanguageLevel());
        assertEquals(List.of("idea:core"), app.getDependencyKeys());
        assertEquals(List.of(path("lib/util.jar")), app.getLibraryPaths());

        // 顶层字段取第一个模块
        assertEquals("/jdk/8", config.getJdkPath());
    }

    @Test
    void mavenWinsOverIdeaForSameModuleDir() throws Exception {
        SampleProjects.createMavenMultiModule(root);
        // IDEA 中为 shop-common 配置了 JDK 17，并有一个没有源码目录的根聚合模块
        SampleProjects.write(root, ".idea/modules.xml", """
                <project version="4"><component name="ProjectModuleManager"><modules>
                  <module filepath="$PROJECT_DIR$/shop.iml" />
                  <module filepath="$PROJECT_DIR$/shop-common/shop-common.iml" />
                </modules></component></project>
                """);
        SampleProjects.write(root, "shop.iml", """
                <module type="JAVA_MODULE" version="4"><component name="NewModuleRootManager">
                  <content url="file://$MODULE_DIR$" /><orderEntry type="inheritedJdk" />
                </component></module>
                """);
        SampleProjects.write(root, "shop-common/shop-common.iml", """
                <module type="JAVA_MODULE" version="4"><component name="NewModuleRootManager" LANGUAGE_LEVEL="JDK_17">
                  <output url="file://$MODULE_DIR$/target/classes" />
                  <content url="file://$MODULE_DIR$"><sourceFolder url="file://$MODULE_DIR$/src/main/java" isTestSource="false" /></content>
                  <orderEntry type="jdk" jdkName="temurin-17" jdkType="JavaSDK" />
                </component></module>
                """);
        EasyIdeaConfig config = new EasyIdeaConfigReader(null, null).read(root.toString(), null);
        assertEquals(3, config.getModuleConfigList().size());
        EasyModuleConfig common = module(config, "shop-common");
        assertEquals(EasyModuleConfig.SOURCE_MAVEN, common.getConfigSource());
        // 源码目录以 pom 为准（包含 build-helper 目录），JDK 名称来自 IDEA
        assertEquals(2, common.getSourceDirs().size());
        assertEquals("temurin-17", common.getJdkName());
        // pom 中声明的语言级别优先
        assertEquals("8", common.getLanguageLevel());
    }

    @Test
    void conventionFallbackWithoutBuildFiles() throws Exception {
        SampleProjects.write(root, "src/demo/Plain.java", "package demo; class Plain {}");
        EasyIdeaConfig config = new EasyIdeaConfigReader(null, null).read(root.toString(), null);
        assertEquals(1, config.getModuleConfigList().size());
        EasyModuleConfig module = config.getModuleConfigList().get(0);
        assertEquals(EasyModuleConfig.SOURCE_DEFAULT, module.getConfigSource());
        assertEquals(path("src"), module.getSourceDir());
        assertEquals(path("out/production/" + root.getFileName()), module.getClassOutPutDir());
    }

    @Test
    void projectEncodingFromEncodingsXml() throws Exception {
        SampleProjects.createIdeaMultiModule(root);
        SampleProjects.write(root, ".idea/encodings.xml", """
                <?xml version="1.0" encoding="UTF-8"?>
                <project version="4"><component name="Encoding">
                  <file url="PROJECT" charset="GBK" />
                </component></project>
                """);
        EasyIdeaConfig config = new EasyIdeaConfigReader(null, null).read(root.toString(), null);
        assertEquals("GBK", module(config, "core").getEncoding());
        assertEquals("GBK", module(config, "app").getEncoding());
    }

    @Test
    void projectEncodingFromDefaultCharsetAttribute() throws Exception {
        SampleProjects.createIdeaMultiModule(root);
        SampleProjects.write(root, ".idea/encodings.xml", """
                <?xml version="1.0" encoding="UTF-8"?>
                <project version="4"><component name="Encoding" defaultCharset="GB18030" />
                </project>
                """);
        EasyIdeaConfig config = new EasyIdeaConfigReader(null, null).read(root.toString(), null);
        assertEquals("GB18030", module(config, "core").getEncoding());
    }

    @Test
    void mavenEncodingWinsOverEncodingsXml() throws Exception {
        SampleProjects.createMavenMultiModule(root);
        SampleProjects.write(root, ".idea/encodings.xml", """
                <?xml version="1.0" encoding="UTF-8"?>
                <project version="4"><component name="Encoding">
                  <file url="PROJECT" charset="GBK" />
                </component></project>
                """);
        EasyIdeaConfig config = new EasyIdeaConfigReader(null, null).read(root.toString(), null);
        // pom 声明 UTF-8 时以 pom 为准
        assertEquals("UTF-8", module(config, "shop-common").getEncoding());
    }

    @Test
    void ideaUrlToLocalPath() {
        String p = EasyIdeaConfigReader.toLocalPath("jar://$MODULE_DIR$/lib/a.jar!/", "/m", "/p");
        assertEquals(new File("/m/lib/a.jar").toPath().normalize().toString(), p);
        String q = EasyIdeaConfigReader.toLocalPath("file://$PROJECT_DIR$/out/", null, "/p");
        assertEquals(new File("/p/out").toPath().normalize().toString(), q);
    }
}
