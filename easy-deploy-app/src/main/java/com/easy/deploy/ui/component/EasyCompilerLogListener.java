package com.easy.deploy.ui.component;

import com.easy.deploy.core.global.event.bean.EasyResult;
import com.easy.deploy.core.global.event.notice.EasyNoticeEvent;
import com.easy.deploy.core.global.event.notice.EasyNoticeListener;

import java.util.function.Consumer;

class EasyCompilerLogListener implements EasyNoticeListener {
    private final Consumer<String> output;

    EasyCompilerLogListener(Consumer<String> output) {
        this.output = output;
    }

    @Override
    public void onResult(EasyNoticeEvent event) {
        if (event.getSource() instanceof EasyResult result
                && result.getType() == null
                && result.getData() instanceof String message) {
            output.accept(message);
        }
    }
}
