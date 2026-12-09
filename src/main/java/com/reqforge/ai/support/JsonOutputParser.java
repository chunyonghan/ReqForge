package com.reqforge.ai.support;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 解析模型要求返回的 JSON 对象。
 *
 * <p>解决问题：模型偶尔会把 JSON 放进 ```json 代码围栏，节点需要把格式错误明确反馈给修复 Prompt。
 * 不这么做会怎样：解析异常直接变成无上下文的 500，模型也不知道应该修哪里。
 * 如何验证：测试裸 JSON、代码围栏、数组和截断文本四种输入。
 * 大白话：这是把模型的回答先验收成“确实是一张 JSON 表”。</p>
 */
public class JsonOutputParser {

    private final ObjectMapper objectMapper;

    public JsonOutputParser(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public JsonNode parseObject(String text) {
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("model output is blank");
        }
        String normalized = stripCodeFence(text.trim());
        try {
            JsonNode node = objectMapper.readTree(normalized);
            if (node == null || !node.isObject()) {
                throw new IllegalArgumentException("model output must be a JSON object");
            }
            return node;
        } catch (JsonProcessingException ex) {
            throw new IllegalArgumentException("model output is not valid JSON", ex);
        }
    }

    public String requiredText(JsonNode object, String fieldName) {
        JsonNode value = object == null ? null : object.get(fieldName);
        if (value == null || !value.isTextual() || value.asText().isBlank()) {
            throw new IllegalArgumentException("model JSON field is blank: " + fieldName);
        }
        return value.asText();
    }

    private static String stripCodeFence(String text) {
        if (!text.startsWith("```") || !text.endsWith("```")) {
            return text;
        }
        int firstLineEnd = text.indexOf('\n');
        if (firstLineEnd < 0) {
            return text;
        }
        return text.substring(firstLineEnd + 1, text.length() - 3).trim();
    }
}
