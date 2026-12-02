package com.easy.deploy.core.global.event.bean;

public class EasyResult {
    private String type;
    private boolean success;
    private Object data;

    public EasyResult(String type, boolean success) {
        this.type = type;
        this.success = success;
    }

    public EasyResult(String type) {
        this.type = type;
        this.success = true;
    }

    public EasyResult() {

    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public boolean isSuccess() {
        return success;
    }

    public void setSuccess(boolean success) {
        this.success = success;
    }

    public Object getData() {
        return data;
    }

    public void setData(Object data) {
        this.data = data;
    }
}
