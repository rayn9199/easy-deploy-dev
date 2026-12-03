package com.easy.deploy.mcp.config;

import com.easy.deploy.core.i18n.Messages;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.ai.tool.metadata.ToolMetadata;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * 工具说明国际化
 *
 * 注解（@Tool / @ToolParam）的 description 只能是常量，所以注解中写的是消息键，例如
 * description = "mcp.tool.listServers.description"。这里把工具定义中的这些键替换为当前语言的文字：
 * - 工具说明 description；
 * - inputSchema JSON 中所有 "description" 字段（参数说明）。
 * 不是消息键的文字原样保留。工具调用本身直接转给原来的 ToolCallback。
 */
public final class LocalizedToolCallbacks {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private LocalizedToolCallbacks() {
    }

    public static ToolCallbackProvider wrap(ToolCallbackProvider provider) {
        List<ToolCallback> localized = new ArrayList<>();
        for (ToolCallback callback : provider.getToolCallbacks()) {
            localized.add(localize(callback));
        }
        return ToolCallbackProvider.from(localized);
    }

    public static ToolCallback localize(ToolCallback callback) {
        ToolDefinition original = callback.getToolDefinition();
        ToolDefinition definition = ToolDefinition.builder()
                .name(original.name())
                .description(translate(original.description()))
                .inputSchema(localizeSchema(original.inputSchema()))
                .build();
        return new LocalizedToolCallback(callback, definition);
    }

    /**
     * 是消息键就翻译，否则原样返回
     */
    static String translate(String text) {
        if (text == null) {
            return null;
        }
        String key = text.trim();
        return Messages.has(key) ? Messages.get(key) : text;
    }

    /**
     * 翻译 JSON Schema 中所有 "description" 字段；解析失败时原样返回
     */
    static String localizeSchema(String inputSchema) {
        if (inputSchema == null || inputSchema.isBlank()) {
            return inputSchema;
        }
        try {
            JsonNode root = MAPPER.readTree(inputSchema);
            translateDescriptions(root);
            return MAPPER.writeValueAsString(root);
        } catch (Exception e) {
            return inputSchema;
        }
    }

    private static void translateDescriptions(JsonNode node) {
        if (node instanceof ObjectNode object) {
            Iterator<Map.Entry<String, JsonNode>> fields = object.fields();
            List<Map.Entry<String, JsonNode>> entries = new ArrayList<>();
            fields.forEachRemaining(entries::add);
            for (Map.Entry<String, JsonNode> entry : entries) {
                JsonNode value = entry.getValue();
                if ("description".equals(entry.getKey()) && value.isTextual()) {
                    object.put("description", translate(value.asText()));
                } else {
                    translateDescriptions(value);
                }
            }
        } else if (node instanceof ArrayNode array) {
            for (JsonNode item : array) {
                translateDescriptions(item);
            }
        }
    }

    /**
     * 只替换工具定义，调用和元数据转给原来的回调
     */
    private static final class LocalizedToolCallback implements ToolCallback {

        private final ToolCallback delegate;
        private final ToolDefinition definition;

        private LocalizedToolCallback(ToolCallback delegate, ToolDefinition definition) {
            this.delegate = delegate;
            this.definition = definition;
        }

        @Override
        public ToolDefinition getToolDefinition() {
            return definition;
        }

        @Override
        public ToolMetadata getToolMetadata() {
            return delegate.getToolMetadata();
        }

        @Override
        public String call(String toolInput) {
            return delegate.call(toolInput);
        }

        @Override
        public String call(String toolInput, ToolContext toolContext) {
            return delegate.call(toolInput, toolContext);
        }
    }
}
