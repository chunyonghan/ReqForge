package com.reqforge.ai.model;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * OpenAI 兼容工具定义。
 *
 * <p>工具定义只描述“模型可以请求什么”，真正的执行仍由 Java 代码完成。
 * 这样可以把外部知识查询、业务写入等副作用挡在明确的服务边界之后。</p>
 *
 * <p>课程映射：第 24/26 章 Tool 治理与结构化参数；笔记外知识：OpenAI 兼容
 * {@code tools.function.parameters} JSON Schema 的请求格式。</p>
 */
public record ModelToolDefinition(String name, String description, JsonNode parameters) {

    public ModelToolDefinition {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("tool name must not be blank");
        }
        if (description == null || description.isBlank()) {
            throw new IllegalArgumentException("tool description must not be blank");
        }
        if (parameters == null || !parameters.isObject()) {
            throw new IllegalArgumentException("tool parameters must be a JSON object");
        }
        parameters = parameters.deepCopy();
    }

    /** 将内部定义转换为 Chat Completions 请求中的 tools 元素。 */
    public ObjectNode toRequestNode(ObjectMapper objectMapper) {
        ObjectNode tool = objectMapper.createObjectNode();
        tool.put("type", "function");
        ObjectNode function = tool.putObject("function");
        function.put("name", name);
        function.put("description", description);
        function.set("parameters", parameters.deepCopy());
        return tool;
    }
}
