package com.easy.deploy.core.reader.maven;

import com.easy.deploy.core.reader.beans.idea.EasyModuleConfig;
import com.easy.deploy.core.support.SampleProjects;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class MavenProjectReaderTest {

    @TempDir
    Path root;

    @TempDir
    Path emptyRepo;

    private Map<String, EasyModuleConfig> readModules() throws Exception {
        SampleProjects.createMavenMultiModule(root);
        List<EasyModuleConfig> modules = new MavenProjectReader(emptyRepo.toFile()).read(root.toString());
        return modules.stream().collect(Collectors.toMap(EasyModuleConfig::getArtifactId, Function.identity()));
    }

    private String path(String relative) {
        return root.resolve(relative.replace('/', File.separatorChar)).toString();
    }

    @Test
    void readsNestedModulesAndSkipsAggregators() throws Exception {
        Map<String, EasyModuleConfig> modules = readModules();
        // shop、services 是 packaging=pom 的聚合模块，不返回；shop-web 只在 profile 中声明
        assertEquals(3, modules.size(), modules.keySet().toString());
        assertTrue(modules.containsKey("shop-common"));
        assertTrue(modules.containsKey("order-service"));
        assertTrue(modules.containsKey("shop-web"));
        for (EasyModuleConfig module : modules.values()) {
            assertEquals(EasyModuleConfig.SOURCE_MAVEN, module.getConfigSource());
            assertEquals(root.toString(), module.getProjectRoot());
            assertEquals("demo", module.getGroupId());
        }
    }

    @Test
    void customResourceDirAndBuildHelperSource() throws Exception {
        EasyModuleConfig common = readModules().get("shop-common");
        assertEquals(List.of(path("shop-common/src/main/java"), path("shop-common/src/extra/java")), common.getSourceDirs());
        assertEquals(List.of(path("shop-common/src/main/config")), common.getResourceDirs());
        assertEquals(path("shop-common/target/classes"), common.getClassOutPutDir());
        // 继承父 pom 的 maven.compiler.target=1.8
        assertEquals("8", common.getLanguageLevel());
        assertFalse(common.isUseRelease());
        assertEquals("UTF-8", common.getEncoding());
    }

    @Test
    void customOutputDirectoryReleaseAndDependencies() throws Exception {
        EasyModuleConfig order = readModules().get("order-service");
        assertEquals(path("services/order-service/target/custom-classes"), order.getClassOutPutDir());
        assertEquals("11", order.getLanguageLevel());
        assertTrue(order.isUseRelease());
        assertTrue(order.getCompilerArgs().contains("-parameters"));
        // ${project.groupId} 被替换；test 范围依赖不计入
        assertEquals(List.of("demo:shop-common"), order.getDependencyKeys());
    }

    @Test
    void warModuleHasWebappDir() throws Exception {
        EasyModuleConfig web = readModules().get("shop-web");
        assertEquals("war", web.getPackaging());
        assertEquals(path("shop-web/src/main/webapp"), web.getWebappDir());
        assertEquals(List.of(path("shop-web/src/main/resources")), web.getResourceDirs());
    }

    @Test
    void generatedSourcesAreSourceDirs() throws Exception {
        SampleProjects.createMavenMultiModule(root);
        SampleProjects.write(root, "shop-common/target/generated-sources/protobuf/demo/P.java", "package demo; class P {}");
        SampleProjects.write(root, "shop-common/target/generated-sources/annotations/demo/A.java", "package demo; class A {}");
        List<EasyModuleConfig> modules = new MavenProjectReader(emptyRepo.toFile()).read(root.toString());
        EasyModuleConfig common = modules.stream().filter(m -> "shop-common".equals(m.getArtifactId())).findFirst().orElseThrow();
        assertTrue(common.getSourceDirs().contains(path("shop-common/target/generated-sources/protobuf")));
        assertFalse(common.getSourceDirs().contains(path("shop-common/target/generated-sources/annotations")));
    }

    @Test
    void externalParentFromLocalRepository() throws Exception {
        // 外部父 pom 放在“本地仓库”中，提供 release 和 parameters
        SampleProjects.write(emptyRepo, "org/example/corp-parent/2.0/corp-parent-2.0.pom", """
                <project>
                  <modelVersion>4.0.0</modelVersion>
                  <groupId>org.example</groupId><artifactId>corp-parent</artifactId><version>2.0</version>
                  <packaging>pom</packaging>
                  <properties>
                    <java.version>17</java.version>
                    <maven.compiler.release>${java.version}</maven.compiler.release>
                  </properties>
                </project>
                """);
        SampleProjects.write(root, "pom.xml", """
                <project>
                  <modelVersion>4.0.0</modelVersion>
                  <parent><groupId>org.example</groupId><artifactId>corp-parent</artifactId><version>2.0</version><relativePath/></parent>
                  <groupId>demo</groupId><artifactId>single</artifactId><version>1.0</version>
                  <properties><java.version>21</java.version></properties>
                </project>
                """);
        List<EasyModuleConfig> modules = new MavenProjectReader(emptyRepo.toFile()).read(root.toString());
        assertEquals(1, modules.size());
        // 子 pom 覆盖 java.version，父 pom 的 ${java.version} 用子 pom 的值
        assertEquals("21", modules.get(0).getLanguageLevel());
        assertTrue(modules.get(0).isUseRelease());
        assertEquals(path("src/main/java"), modules.get(0).getSourceDir());
    }

    @Test
    void normalizeLevel() {
        assertEquals("8", MavenProjectReader.normalizeLevel("1.8"));
        assertEquals("17", MavenProjectReader.normalizeLevel("17"));
        assertNull(MavenProjectReader.normalizeLevel(null));
    }
}
