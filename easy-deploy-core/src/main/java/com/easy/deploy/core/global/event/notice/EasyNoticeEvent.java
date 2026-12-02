package com.easy.deploy.core.global.event.notice;

import com.easy.deploy.core.global.event.bean.EasyResult;

import java.util.EventObject;

public class EasyNoticeEvent extends EventObject {
    public EasyNoticeEvent(EasyResult result) {
        super(result);
    }
}
