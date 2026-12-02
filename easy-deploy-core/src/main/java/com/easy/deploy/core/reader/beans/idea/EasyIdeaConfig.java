package com.easy.deploy.core.reader.beans.idea;

import java.util.ArrayList;
import java.util.List;

public class EasyIdeaConfig {

    private String sourceDir;

    private String classOutPutDir;

    private String languageLevel;

    private String jdkName;

    private String jdkPath;

    /**
     * 多模块配置列表
     * 单模块项目时列表大小为 1
     */
    private List<EasyModuleConfig> moduleConfigList = new ArrayList<>();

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

    public String getJdkPath() {
        return jdkPath;
    }

    public void setJdkPath(String jdkPath) {
        this.jdkPath = jdkPath;
    }

    public String getJdkName() {
        return jdkName;
    }

    public void setJdkName(String jdkName) {
        this.jdkName = jdkName;
    }

    public List<EasyModuleConfig> getModuleConfigList() {
        return moduleConfigList;
    }

    public void setModuleConfigList(List<EasyModuleConfig> moduleConfigList) {
        this.moduleConfigList = moduleConfigList;
    }

    @Override
    public String toString() {
        return "EasyIdeaConfig{" +
                "classOutPutDir='" + classOutPutDir + '\'' +
                ", languageLevel='" + languageLevel + '\'' +
                ", jdkName='" + jdkName + '\'' +
                ", jdkPath='" + jdkPath + '\'' +
                '}';
    }
}
