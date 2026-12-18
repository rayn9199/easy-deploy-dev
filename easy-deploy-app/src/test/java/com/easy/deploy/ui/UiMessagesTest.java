package com.easy.deploy.ui;

import com.easy.deploy.core.i18n.MessageKeyVerifier;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

class UiMessagesTest {

    @Test
    void uiResourcesAreConsistentAndCodeHasNoChineseLiterals() throws Exception {
        List<String> problems = MessageKeyVerifier.verify(Path.of("src/main/java"), List.of("ui", "ui-repo", "ui-host", "ui-mcp"));
        assertTrue(problems.isEmpty(), String.join("\n", problems));
    }
}
