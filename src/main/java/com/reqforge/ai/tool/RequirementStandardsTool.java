package com.reqforge.ai.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.reqforge.ai.model.ModelToolCall;
import com.reqforge.ai.model.ModelToolDefinition;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * Reviewer Lite 使用的最小规范查询工具。
 *
 * <p>解决的问题：Reviewer 在发现语义问题时需要一个可追溯的检查依据，但模块 5
 * 的 RAG 尚未进入论文闭环，所以这里用内存中的少量固定条目模拟工具边界。
 * 工具只读、不产生业务副作用，后续可以替换内部实现而不改变工具名和参数契约。</p>
 *
 * <p>课程映射：第 24/26 章 Tool 注册、参数校验和错误治理；笔记外知识：
 * 用 JSON Schema 描述函数参数，让模型知道可调用工具的输入边界。</p>
 */
@Component
public class RequirementStandardsTool {

    public static final String NAME = "search_requirement_standards";
    private static final int MAX_QUERY_LENGTH = 200;
    private static final int MAX_RESULTS = 5;

    private final ObjectMapper objectMapper;
    private final List<StandardEntry> entries = List.of(
            new StandardEntry("traceability", "TR-001", "每条功能需求应能追溯到原文连续引用。"),
            new StandardEntry("nfr", "NFR-001", "非功能需求应明确质量属性；没有依据的指标标记为待确认。"),
            new StandardEntry("questions", "Q-001", "原文没有明确答案的问题放入 openQuestions，不得伪装成已确认事实。"),
            new StandardEntry("diagram", "D-001", "用例图和流程图只能表达结构化需求中已经出现的参与者、动作和异常。"),
            new StandardEntry("repair", "R-001", "修复只针对 Reviewer 或确定性门禁指出的问题，并设置轮次上限。"));

    public RequirementStandardsTool(ObjectMapper objectMapper) {
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper must not be null");
    }

    /** 返回 OpenAI 兼容 tools.function.parameters 定义。 */
    public ModelToolDefinition definition() {
        ObjectNode parameters = objectMapper.createObjectNode();
        parameters.put("type", "object");
        ObjectNode properties = parameters.putObject("properties");
        properties.putObject("query")
                .put("type", "string")
                .put("description", "要查询的需求工程规范关键词")
                .put("minLength", 1)
                .put("maxLength", MAX_QUERY_LENGTH);
        ArrayNode required = parameters.putArray("required");
        required.add("query");
        parameters.put("additionalProperties", false);
        return new ModelToolDefinition(NAME, "查询 ReqForge 内置的需求分析和模型图规范。", parameters);
    }

    /**
     * 执行一次模型工具请求。任何参数错误都转成结构化错误，不把异常堆栈交给模型。
     */
    public String execute(ModelToolCall call) {
        if (call == null || !NAME.equals(call.name())) {
            return error("UNKNOWN_TOOL", "工具名称不在白名单中。");
        }
        try {
            JsonNode arguments = objectMapper.readTree(call.argumentsJson());
            String query = arguments.path("query").asText("").trim();
            if (query.isBlank() || query.length() > MAX_QUERY_LENGTH) {
                return error("INVALID_ARGUMENT", "query 必须是 1 到 200 个字符。");
            }
            String normalized = query.toLowerCase(Locale.ROOT);
            List<StandardEntry> matches = entries.stream()
                    .filter(entry -> entry.content().toLowerCase(Locale.ROOT).contains(normalized)
                            || entry.category().toLowerCase(Locale.ROOT).contains(normalized)
                            || entry.ruleId().toLowerCase(Locale.ROOT).contains(normalized))
                    .limit(MAX_RESULTS)
                    .toList();
            ObjectNode result = objectMapper.createObjectNode();
            result.put("tool", NAME);
            result.put("query", query);
            ArrayNode items = result.putArray("items");
            matches.forEach(entry -> items.addObject()
                    .put("category", entry.category())
                    .put("ruleId", entry.ruleId())
                    .put("content", entry.content()));
            result.put("matched", !matches.isEmpty());
            return result.toString();
        } catch (Exception ex) {
            return error("INVALID_ARGUMENT", "工具参数不是合法 JSON 对象。");
        }
    }

    private String error(String code, String message) {
        ObjectNode result = objectMapper.createObjectNode();
        result.put("tool", NAME);
        result.put("errorCode", code);
        result.put("message", message);
        return result.toString();
    }

    private record StandardEntry(String category, String ruleId, String content) {
    }
}
