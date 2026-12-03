package com.easy.deploy.core.deploy.transform;

import com.easy.deploy.core.deploy.bean.EasyDeployFile;
import com.easy.deploy.core.reader.beans.CommitLogFile;
import com.easy.deploy.core.reader.beans.idea.EasyModuleConfig;
import com.easy.deploy.core.reader.maven.MavenProjectReader;
import com.easy.deploy.core.support.SampleProjects;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class DeployFileTransformerTest {

    @TempDir
    Path root;

    @TempDir
    Path emptyRepo;

    private List<EasyModuleConfig> modules;

    @BeforeEach
    void setUp() throws Exception {
        SampleProjects.createMavenMultiModule(root);
        modules = new MavenProjectReader(emptyRepo.toFile()).read(root.toString());
    }

    private List<EasyDeployFile> transform(String relative) {
        CommitLogFile file = new CommitLogFile();
        String abs = root.resolve(relative.replace('/', File.separatorChar)).toString();
        file.setLocalAbsPath(abs);
        int dot = abs.lastIndexOf('.');
        file.setExtension(dot >= 0 ? abs.substring(dot + 1) : "");
        file.setLastModifyTime(new File(abs).lastModified());
        return DeployFileTransformer.transform(file, modules, root.toString());
    }

    @Test
    void javaInNestedModuleMapsToCustomOutputDir() throws Exception {
        SampleProjects.write(root, "services/order-service/target/custom-classes/demo/order/OrderService.class", "x");
        SampleProjects.write(root, "services/order-service/target/custom-classes/demo/order/OrderService$1.class", "x");
        SampleProjects.write(root, "services/order-service/target/custom-classes/demo/order/OrderServiceImpl.class", "x");
        List<EasyDeployFile> files = transform("services/order-service/src/main/java/demo/order/OrderService.java");
        EasyDeployFile main = files.get(0);
        assertEquals("demo/order/OrderService.class", main.getRemoteFilePath());
        assertEquals(root.resolve("services/order-service/target/custom-classes/demo/order/OrderService.class").toString(),
                main.getLocalBinaryFileAbsPath());
        assertTrue(main.isBinaryExists());
        // 内部类一起发布；OrderServiceImpl 不是内部类
        List<String> remote = files.stream().map(EasyDeployFile::getRemoteFilePath).sorted().collect(Collectors.toList());
        assertEquals(List.of("demo/order/OrderService$1.class", "demo/order/OrderService.class"), remote);
    }

    @Test
    void javaInBuildHelperSourceDir() {
        List<EasyDeployFile> files = transform("shop-common/src/extra/java/demo/extra/Extra.java");
        assertEquals("demo/extra/Extra.class", files.get(0).getRemoteFilePath());
        assertEquals(root.resolve("shop-common/target/classes/demo/extra/Extra.class").toString(),
                files.get(0).getLocalBinaryFileAbsPath());
        assertFalse(files.get(0).isBinaryExists());
    }

    @Test
    void resourceInCustomResourceDir() {
        List<EasyDeployFile> files = transform("shop-common/src/main/config/app.properties");
        assertEquals(1, files.size());
        assertEquals("app.properties", files.get(0).getRemoteFilePath());
        assertEquals(root.resolve("shop-common/src/main/config/app.properties").toString(),
                files.get(0).getLocalBinaryFileAbsPath());
    }

    @Test
    void resourceInDefaultResourceDir() {
        List<EasyDeployFile> files = transform("services/order-service/src/main/resources/mapper/OrderMapper.xml");
        assertEquals("mapper/OrderMapper.xml", files.get(0).getRemoteFilePath());
    }

    @Test
    void webappFile() {
        assertEquals("WEB-INF/web.xml", transform("shop-web/src/main/webapp/WEB-INF/web.xml").get(0).getRemoteFilePath());
        assertEquals("js/app.js", transform("shop-web/src/main/webapp/js/app.js").get(0).getRemoteFilePath());
    }

    @Test
    void fileOutsideModulesFallsBackToRepoRelativePath() {
        assertEquals("pom.xml", transform("pom.xml").get(0).getRemoteFilePath());
        assertEquals("services/pom.xml", transform("services/pom.xml").get(0).getRemoteFilePath());
    }

    @Test
    void fallbackRelativePathStripsSrc() {
        String rootPath = root.toString();
        assertEquals("conf/a.xml", DeployFileTransformer.fallbackRelativePath(rootPath + "/src/conf/a.xml", rootPath));
        assertEquals("README.md", DeployFileTransformer.fallbackRelativePath(rootPath + File.separator + "README.md", rootPath));
    }
}
