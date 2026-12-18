package com.easy.deploy.mcp;

import com.easy.deploy.core.i18n.MessageKeyVerifier;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

class McpResourcesTest {
    @Test
    void sharedToolResourcesMatchTheirUsages() throws Exception {
        var problems = MessageKeyVerifier.verify(Path.of("src/main/java"), List.of("mcp"));
        assertTrue(problems.isEmpty(), String.join("\n", problems));
    }
}
