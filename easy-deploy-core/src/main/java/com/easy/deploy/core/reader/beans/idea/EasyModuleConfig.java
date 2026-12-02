package com.easy.deploy.core.reader.beans.idea;

/**
 * 单个 IDEA 模块配置
 * 用于多模块项目，每个模块有独立的源码目录和编译输出目录
 */
public class EasyModuleConfig {

    /**
     * 模块名称（通常是 .iml 文件名去掉扩展名）
     */
    private String moduleName;

    /**
     * 模块所在目录（.iml 文件所在目录，$MODULE_DIR$ 解析后的值）
     */
    private String moduleDir;

    /**
     * 源码目录
     */
    private String sourceDir;

    /**
     * 编译输出目录
     */
    private String classOutPutDir;

    /**
     * 语言级别
     */
    private String languageLevel;

    /**
     * JDK 名称
     */
    private String jdkName;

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

    public String getSourceDir() {
        return sourceDir;
    }

    public void setSourceDir(String sourceDir) {
        this.sourceDir = sourceDir;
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

    @Override
    public String toString() {
        return "EasyModuleConfig{" +
                "moduleName='" + moduleName + '\'' +
                ", moduleDir='" + moduleDir + '\'' +
                ", sourceDir='" + sourceDir + '\'' +
                ", classOutPutDir='" + classOutPutDir + '\'' +
                ", languageLevel='" + languageLevel + '\'' +
                ", jdkName='" + jdkName + '\'' +
                '}';
    }
}
