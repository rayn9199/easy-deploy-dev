package com.easy.deploy.ui.event;

import java.util.EventObject;

public class EasyMenuClickedEvent extends EventObject {
    /**
     * Constructs a prototypical Event.
     *
     * @param source The object on which the Event initially occurred.
     * @throws IllegalArgumentException if source is null.
     */
    public EasyMenuClickedEvent(Object source) {
        super(source);
    }
}
