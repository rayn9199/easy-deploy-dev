package com.easy.deploy.core.reader.beans.idea;

import java.util.ArrayList;
import java.util.List;

/**
 * 单个模块配置
 * 来源可以是 Maven pom.xml、IDEA .iml，或者没有构建配置时按目录约定推断。
 * 一个模块可以有多个源码目录和资源目录，所有路径都是本机绝对路径。
 */
public class EasyModuleConfig {

    public static final String SOURCE_MAVEN = "maven";
    public static final String SOURCE_IDEA = "idea";
    public static final String SOURCE_DEFAULT = "default";

    /**
     * 模块名称（Maven 为 artifactId，IDEA 为 .iml 文件名）
     */
    private String moduleName;

    /**
     * 模块所在目录
     */
    private String moduleDir;

    /**
     * Java 源码目录（main，不含 test）
     */
    private List<String> sourceDirs = new ArrayList<>();

    /**
     * 资源目录（main，不含 test）
     */
    private List<String> resourceDirs = new ArrayList<>();

    /**
     * Web 根目录（war 模块，例如 src/main/webapp），没有则为 null
     */
    private String webappDir;

    /**
     * 编译输出目录
     */
    private String classOutPutDir;

    /**
     * 语言级别，例如 8、11、17
     */
    private String languageLevel;

    /**
     * JDK 名称（IDEA 中的 SDK 名称）
     */
    private String jdkName;

    /**
     * 源码编码
     */
    private String encoding;

    /**
     * Maven 坐标
     */
    private String groupId;
    private String artifactId;
    private String packaging;

    /**
     * pom.xml 路径（Maven 模块）
     */
    private String pomPath;

    /**
     * 直接依赖的 groupId:artifactId 列表，用于确定同一项目内模块的编译顺序
     */
    private List<String> dependencyKeys = new ArrayList<>();

    /**
     * 配置来源：maven / idea / default
     */
    private String configSource;

    /**
     * 所属项目根目录（Maven 为最顶层聚合 pom 所在目录，执行 mvn 的目录）
     */
    private String projectRoot;

    /**
     * 编译时使用 --release（Maven 配置了 release），否则使用 -source/-target
     */
    private boolean useRelease;

    /**
     * 额外的依赖库：jar 文件路径，或以 * 结尾的目录通配（IDEA 库、lib 目录、WEB-INF/lib）
     */
    private List<String> libraryPaths = new ArrayList<>();

    /**
     * 注解处理器路径（maven-compiler-plugin annotationProcessorPaths，已解析为本地 jar）
     */
    private List<String> annotationProcessorPaths = new ArrayList<>();

    /**
     * 额外的 javac 参数（maven-compiler-plugin 的 parameters=true → -parameters，以及 compilerArgs）
     */
    private List<String> compilerArgs = new ArrayList<>();

    public List<String> getCompilerArgs() {
        return compilerArgs;
    }

    public void setCompilerArgs(List<String> compilerArgs) {
        this.compilerArgs = compilerArgs == null ? new ArrayList<>() : compilerArgs;
    }

    public String getModuleName() {
        return moduleName;
    }

    public void setModuleName(String moduleName) {
        this.moduleName = moduleName;
    }

    public String getModuleDir() {
        return moduleDir;
    }

    public void setModuleDir(String moduleDir) {
        this.moduleDir = moduleDir;
    }

    /**
     * 主源码目录（第一个源码目录），兼容旧代码
     */
    public String getSourceDir() {
        return sourceDirs.isEmpty() ? null : sourceDirs.get(0);
    }

    /**
     * 设置主源码目录：放到源码目录列表的第一位
     */
    public void setSourceDir(String sourceDir) {
        if (sourceDir == null) {
            return;
        }
        sourceDirs.remove(sourceDir);
        sourceDirs.add(0, sourceDir);
    }

    public List<String> getSourceDirs() {
        return sourceDirs;
    }

    public void setSourceDirs(List<String> sourceDirs) {
        this.sourceDirs = sourceDirs == null ? new ArrayList<>() : sourceDirs;
    }

    public void addSourceDir(String dir) {
        if (dir != null && !sourceDirs.contains(dir)) {
            sourceDirs.add(dir);
        }
    }

    public List<String> getResourceDirs() {
        return resourceDirs;
    }

    public void setResourceDirs(List<String> resourceDirs) {
        this.resourceDirs = resourceDirs == null ? new ArrayList<>() : resourceDirs;
    }

    public void addResourceDir(String dir) {
        if (dir != null && !resourceDirs.contains(dir)) {
            resourceDirs.add(dir);
        }
    }

    public String getWebappDir() {
        return webappDir;
    }

    public void setWebappDir(String webappDir) {
        this.webappDir = webappDir;
    }

    public String getClassOutPutDir() {
        return classOutPutDir;
    }

    public void setClassOutPutDir(String classOutPutDir) {
        this.classOutPutDir = classOutPutDir;
    }

    public String getLanguageLevel() {
        return languageLevel;
    }

    public void setLanguageLevel(String languageLevel) {
        this.languageLevel = languageLevel;
    }

    public String getJdkName() {
        return jdkName;
    }

    public void setJdkName(String jdkName) {
        this.jdkName = jdkName;
    }

    public String getEncoding() {
        return encoding;
    }

    public void setEncoding(String encoding) {
        this.encoding = encoding;
    }

    public String getGroupId() {
        return groupId;
    }

    public void setGroupId(String groupId) {
        this.groupId = groupId;
    }

    public String getArtifactId() {
        return artifactId;
    }

    public void setArtifactId(String artifactId) {
        this.artifactId = artifactId;
    }

    public String getPackaging() {
        return packaging;
    }

    public void setPackaging(String packaging) {
        this.packaging = packaging;
    }

    public String getPomPath() {
        return pomPath;
    }

    public void setPomPath(String pomPath) {
        this.pomPath = pomPath;
    }

    public List<String> getDependencyKeys() {
        return dependencyKeys;
    }

    public void setDependencyKeys(List<String> dependencyKeys) {
        this.dependencyKeys = dependencyKeys == null ? new ArrayList<>() : dependencyKeys;
    }

    public String getConfigSource() {
        return configSource;
    }

    public void setConfigSource(String configSource) {
        this.configSource = configSource;
    }

    public String getProjectRoot() {
        return projectRoot;
    }

    public void setProjectRoot(String projectRoot) {
        this.projectRoot = projectRoot;
    }

    public boolean isUseRelease() {
        return useRelease;
    }

    public void setUseRelease(boolean useRelease) {
        this.useRelease = useRelease;
    }

    public List<String> getLibraryPaths() {
        return libraryPaths;
    }

    public void setLibraryPaths(List<String> libraryPaths) {
        this.libraryPaths = libraryPaths == null ? new ArrayList<>() : libraryPaths;
    }

    public void addLibraryPath(String path) {
        if (path != null && !libraryPaths.contains(path)) {
            libraryPaths.add(path);
        }
    }

    public List<String> getAnnotationProcessorPaths() {
        return annotationProcessorPaths;
    }

    public void setAnnotationProcessorPaths(List<String> annotationProcessorPaths) {
        this.annotationProcessorPaths = annotationProcessorPaths == null ? new ArrayList<>() : annotationProcessorPaths;
    }

    public boolean isMaven() {
        return SOURCE_MAVEN.equals(configSource);
    }

    /**
     * Maven 坐标 groupId:artifactId，非 Maven 模块返回 null
     */
    public String getMavenKey() {
        if (groupId == null || artifactId == null) {
            return null;
        }
        return groupId + ":" + artifactId;
    }

    /**
     * 模块在项目内的唯一键：Maven 模块为 groupId:artifactId，其他为 idea:模块名
     * dependencyKeys 中保存的就是被依赖模块的这个键
     */
    public String getModuleKey() {
        String mavenKey = getMavenKey();
        return mavenKey != null ? mavenKey : "idea:" + moduleName;
    }

    @Override
    public String toString() {
        return "EasyModuleConfig{" +
                "moduleName='" + moduleName + '\'' +
                ", configSource='" + configSource + '\'' +
                ", moduleDir='" + moduleDir + '\'' +
                ", sourceDirs=" + sourceDirs +
                ", resourceDirs=" + resourceDirs +
                ", webappDir='" + webappDir + '\'' +
                ", classOutPutDir='" + classOutPutDir + '\'' +
                ", languageLevel='" + languageLevel + '\'' +
                ", jdkName='" + jdkName + '\'' +
                '}';
    }
}
