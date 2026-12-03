package com.easy.deploy.core.reader.constant;

public enum EasyEnvEnum {

    ALLTIME("全天候"),PRE_PROD("准生产"); // i18n-ignore: 未使用的旧字段

    private String name;

    EasyEnvEnum(String name) {
        this.name = name;
    }

}
