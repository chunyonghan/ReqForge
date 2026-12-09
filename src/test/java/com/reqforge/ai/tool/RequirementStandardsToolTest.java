package com.reqforge.ai.tool;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.reqforge.ai.model.ModelToolCall;
import org.junit.jupiter.api.Test;

/**
 * Tool Calling 工具单测：验证参数契约、白名单和结构化结果。
 * 这里不请求外部模型，确保工具本身可重复运行。
 */
class RequirementStandardsToolTest {

    private final RequirementStandardsTool tool = new RequirementStandardsTool(new ObjectMapper());

    @Test
    void definitionAndSearchReturnBoundedStructuredResult() {
        assertTrue(tool.definition().parameters().path("required").toString().contains("query"));
        String result = tool.execute(new ModelToolCall("call-1", RequirementStandardsTool.NAME,
                "{\"query\":\"需求\"}"));
        assertTrue(result.contains("\"tool\":\"search_requirement_standards\""));
        assertTrue(result.contains("\"matched\":true"));
    }

    @Test
    void invalidArgumentsAreReturnedAsToolError() {
        String result = tool.execute(new ModelToolCall("call-2", RequirementStandardsTool.NAME,
                "{\"query\":\"\"}"));
        assertTrue(result.contains("INVALID_ARGUMENT"));
    }
}
