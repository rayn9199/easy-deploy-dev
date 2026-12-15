package com.easy.deploy.core.reader.util;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class PathUtilsTest {

    @TempDir
    Path root;

    private String abs(String relative) {
        return root.resolve(relative).toString();
    }

    @Test
    void relativeToProjectRootKeepsModuleAndSrcDirs() {
        // 旧的 toRelativePath 会去掉 src/，这里要保留完整的相对路径
        assertEquals("easy-deploy-core/src/main/java/com/a/Foo.java",
                PathUtils.toProjectRelativePath(abs("easy-deploy-core/src/main/java/com/a/Foo.java"), root.toString()));
        assertEquals("src/main/resources/app.yml",
                PathUtils.toProjectRelativePath(abs("src/main/resources/app.yml"), root.toString()));
        assertEquals("pom.xml", PathUtils.toProjectRelativePath(abs("pom.xml"), root.toString()));
    }

    @Test
    void rootWithTrailingSeparator() {
        assertEquals("a/b.txt", PathUtils.toProjectRelativePath(abs("a/b.txt"), root.toString() + "/"));
    }

    @Test
    void sameNamePrefixIsNotTreatedAsInsideRoot() {
        // /x/project-old 不在 /x/project 下
        String sibling = root.getParent().resolve(root.getFileName() + "-old").resolve("a.txt").toString();
        assertEquals(sibling, PathUtils.toProjectRelativePath(sibling, root.toString()));
    }

    @Test
    void outsideRootOrMissingArgsReturnsInput() {
        String outside = root.getParent().resolve("other/a.txt").toString();
        assertEquals(outside, PathUtils.toProjectRelativePath(outside, root.toString()));
        assertEquals(abs("a.txt"), PathUtils.toProjectRelativePath(abs("a.txt"), null));
        assertEquals(abs("a.txt"), PathUtils.toProjectRelativePath(abs("a.txt"), " "));
        assertNull(PathUtils.toProjectRelativePath(null, root.toString()));
        assertEquals(root.toString(), PathUtils.toProjectRelativePath(root.toString(), root.toString()));
    }
}
