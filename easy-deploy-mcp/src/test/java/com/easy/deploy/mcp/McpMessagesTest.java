package com.easy.deploy.mcp;

import com.easy.deploy.core.i18n.MessageKeyVerifier;
import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.mcp.config.LocalizedToolCallbacks;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.definition.ToolDefinition;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

class McpMessagesTest {

    @AfterEach
    void reset() {
        Messages.setLocale(Locale.ENGLISH);
    }

    @Test
    void mcpResourcesAreConsistentAndCodeHasNoChineseLiterals() throws Exception {
        List<String> problems = MessageKeyVerifier.verify(Path.of("src/main/java"), List.of("mcp"));
        assertTrue(problems.isEmpty(), String.join("\n", problems));
    }

    private static ToolCallback fakeTool() {
        ToolDefinition definition = ToolDefinition.builder()
                .name("list_servers")
                .description("mcp.tool.listServers.description")
                .inputSchema("{\"type\":\"object\",\"properties\":{\"host\":{\"type\":\"string\","
                        + "\"description\":\"mcp.tool.readFile.param.host\"},"
                        + "\"other\":{\"type\":\"string\",\"description\":\"not a key\"}}}")
                .build();
        return new ToolCallback() {
            @Override
            public ToolDefinition getToolDefinition() {
                return definition;
            }

            @Override
            public String call(String toolInput) {
                return "result:" + toolInput;
            }
        };
    }

    private static ToolDefinition localized() {
        ToolCallback[] callbacks = LocalizedToolCallbacks.wrap(ToolCallbackProvider.from(fakeTool())).getToolCallbacks();
        assertEquals(1, callbacks.length);
        assertEquals("result:{}", callbacks[0].call("{}"), "calls are delegated");
        return callbacks[0].getToolDefinition();
    }

    @Test
    void toolDefinitionsFollowTheLanguage() {
        Messages.setLocale(Locale.ENGLISH);
        ToolDefinition en = localized();
        assertEquals("list_servers", en.name());
        assertEquals(Messages.get("mcp.tool.listServers.description"), en.description());
        assertFalse(en.description().startsWith("mcp."));
        assertTrue(en.inputSchema().contains(Messages.get("mcp.tool.readFile.param.host")), en.inputSchema());
        assertTrue(en.inputSchema().contains("not a key"), "non-key descriptions are kept");

        Messages.setLocale(Locale.SIMPLIFIED_CHINESE);
        ToolDefinition zh = localized();
        assertNotEquals(en.description(), zh.description());
        assertTrue(zh.description().matches(".*[\\u4e00-\\u9fff].*"), zh.description());
    }
}
