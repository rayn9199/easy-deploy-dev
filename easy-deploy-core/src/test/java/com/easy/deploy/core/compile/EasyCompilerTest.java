package com.easy.deploy.core.compile;

import com.easy.deploy.core.reader.beans.idea.EasyIdeaConfig;
import com.easy.deploy.core.reader.beans.idea.EasyModuleConfig;
import com.easy.deploy.core.reader.idea.EasyIdeaConfigReader;
import com.easy.deploy.core.support.SampleProjects;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class EasyCompilerTest {

    @TempDir
    Path root;

    @Test
    void ideaClasspathIncludesDependentModuleAndLibraries() throws Exception {
        SampleProjects.createIdeaMultiModule(root);
        EasyIdeaConfig config = new EasyIdeaConfigReader(null, null).read(root.toString(), null);
        EasyModuleConfig app = config.getModuleConfigList().stream()
                .filter(m -> "app".equals(m.getModuleName())).findFirst().orElseThrow();
        List<String> messages = new ArrayList<>();
        List<String> cp = EasyCompiler.buildClasspath(app, config.getModuleConfigList(), root.toString(), messages::add);
        assertNotNull(cp);
        assertEquals(root.resolve("app/build/classes").toString(), cp.get(0));
        assertTrue(cp.contains(root.resolve("out/production/core").toString()), cp.toString());
        assertTrue(cp.contains(root.resolve("lib/util.jar").toString()), cp.toString());
    }

    @Test
    void nonMavenProjectPicksUpLibDirs() throws Exception {
        SampleProjects.write(root, "src/demo/Plain.java", "package demo; class Plain {}");
        SampleProjects.write(root, "WebRoot/WEB-INF/lib/a.jar", "x");
        SampleProjects.write(root, "node_modules/x/lib/ignored.jar", "x");
        EasyIdeaConfig config = new EasyIdeaConfigReader(null, null).read(root.toString(), null);
        EasyModuleConfig module = config.getModuleConfigList().get(0);
        List<String> cp = EasyCompiler.buildClasspath(module, config.getModuleConfigList(), root.toString(), m -> { });
        // 通配符目录必须展开为显式 jar 路径：javac 从 @argfile 读取参数时不会展开通配符
        assertTrue(cp.contains(root.resolve("WebRoot/WEB-INF/lib/a.jar").toString()), cp.toString());
        assertTrue(cp.stream().noneMatch(e -> e.endsWith("*")), cp.toString());
        assertFalse(cp.stream().anyMatch(e -> e.contains("node_modules")), cp.toString());
    }

    @Test
    void argFileQuoting() {
        List<String> lines = EasyCompiler.quoteArgs(List.of("-d", "/Users/me/My Project/out", "C:\\a\\b"));
        assertEquals("-d", lines.get(0));
        assertEquals("\"/Users/me/My Project/out\"", lines.get(1));
        assertEquals("\"C:\\\\a\\\\b\"", lines.get(2));
    }

    @Test
    void jdkLevelParsing() {
        assertEquals(8, JdkLocator.parseLevel("1.8"));
        assertEquals(8, JdkLocator.parseLevel("1.8.0_301"));
        assertEquals(17, JdkLocator.parseLevel("17.0.2"));
        assertEquals(21, JdkLocator.parseLevel("21"));
        assertEquals(-1, JdkLocator.parseLevel(""));
    }

    @Test
    void findsJavacForRunningJdk() {
        String javac = JdkLocator.findJavac(null, "17");
        assertNotNull(javac, "tests run on a JDK, javac should be found");
        assertTrue(new File(javac).isFile());
    }
}
