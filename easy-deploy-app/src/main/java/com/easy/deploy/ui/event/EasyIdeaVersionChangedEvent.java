package com.easy.deploy.ui.event;

import com.easy.deploy.core.reader.beans.idea.EasyIdeaVersion;

import java.util.EventObject;

public class EasyIdeaVersionChangedEvent extends EventObject {
    public EasyIdeaVersionChangedEvent(EasyIdeaVersion event) {
        super(event);
    }
}
