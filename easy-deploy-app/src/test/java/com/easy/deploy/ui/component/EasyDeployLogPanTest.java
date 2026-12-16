package com.easy.deploy.ui.component;

import com.easy.deploy.core.global.event.bean.EasyResult;
import com.easy.deploy.core.global.event.constant.EasyEventConstant;
import com.easy.deploy.core.global.event.notice.EasyNoticeEvent;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EasyDeployLogPanTest {

    @Test
    void acceptsCompilerTextLog() {
        EasyResult result = new EasyResult();
        result.setData("compiler output");

        List<String> messages = new ArrayList<>();
        new EasyCompilerLogListener(messages::add).onResult(new EasyNoticeEvent(result));

        assertEquals(List.of("compiler output"), messages);
    }

    @Test
    void ignoresCompileResultEvents() {
        EasyResult result = new EasyResult(EasyEventConstant.EASY_CODE_COMPILE, true);
        result.setData("not a log event");

        List<String> messages = new ArrayList<>();
        new EasyCompilerLogListener(messages::add).onResult(new EasyNoticeEvent(result));

        assertTrue(messages.isEmpty());
    }

    @Test
    void ignoresNonTextLogData() {
        List<String> messages = new ArrayList<>();
        new EasyCompilerLogListener(messages::add).onResult(new EasyNoticeEvent(new EasyResult()));

        assertTrue(messages.isEmpty());
    }
}
