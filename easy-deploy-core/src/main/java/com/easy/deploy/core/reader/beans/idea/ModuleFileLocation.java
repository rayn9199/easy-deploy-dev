package com.easy.deploy.core.reader.beans.idea;

/**
 * 一个本地文件在模块中的位置
 */
public class ModuleFileLocation {

    public enum Kind {
        /**
         * 在源码目录下（.java 编译为 .class，其他文件按源码目录的相对路径发布）
         */
        SOURCE,
        /**
         * 在资源目录下（按资源目录的相对路径发布，与 .class 同一个根）
         */
        RESOURCE,
        /**
         * 在 web 目录下（war 模块的 src/main/webapp）
         */
        WEBAPP
    }

    private final EasyModuleConfig module;
    private final Kind kind;
    private final String rootDir;
    private final String relativePath;

    public ModuleFileLocation(EasyModuleConfig module, Kind kind, String rootDir, String relativePath) {
        this.module = module;
        this.kind = kind;
        this.rootDir = rootDir;
        this.relativePath = relativePath;
    }

    public EasyModuleConfig getModule() {
        return module;
    }

    public Kind getKind() {
        return kind;
    }

    /**
     * 匹配到的目录（源码目录、资源目录或 web 目录）
     */
    public String getRootDir() {
        return rootDir;
    }

    /**
     * 相对 rootDir 的路径，使用 / 分隔，例如 com/a/Foo.java
     */
    public String getRelativePath() {
        return relativePath;
    }

    @Override
    public String toString() {
        return "ModuleFileLocation{" +
                "module=" + (module == null ? null : module.getModuleName()) +
                ", kind=" + kind +
                ", rootDir='" + rootDir + '\'' +
                ", relativePath='" + relativePath + '\'' +
                '}';
    }
}
