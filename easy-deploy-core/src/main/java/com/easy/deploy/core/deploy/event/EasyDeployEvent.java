package com.easy.deploy.core.deploy.event;

import com.easy.deploy.core.deploy.bean.EasyLogMessage;

import java.util.EventObject;

public class EasyDeployEvent extends EventObject {
    /**
     * Constructs a prototypical Event.
     *
     * @param source The object on which the Event initially occurred.
     * @throws IllegalArgumentException if source is null.
     */
    public EasyDeployEvent(EasyLogMessage source) {
        super(source);
    }
}
