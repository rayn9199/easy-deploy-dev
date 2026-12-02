package com.easy.deploy.core.reader.constant;

/**
 * 提交时文件操作类型，新增、删除、修改
 */
public enum EasyCommitActionEnum {
    ADD("add"),DELETE("delete"),MODIFY("modify"),REPLACE("replace"),CONFLICT("conflict");

    private String value;

    EasyCommitActionEnum(String value) {
        this.value = value;
    }

    public String getValue() {
        return this.value;
    }

    @Override
    public String toString() {
        return value;
    }
}
