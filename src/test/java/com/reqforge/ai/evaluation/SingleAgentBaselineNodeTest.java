package com.reqforge.ai.evaluation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.reqforge.ai.model.ChatModelClient;
import com.reqforge.ai.model.ModelClientException;
import com.reqforge.ai.model.ModelCompletion;
import com.reqforge.ai.model.ModelMessage;
import com.reqforge.ai.model.ModelUsage;
import com.reqforge.ai.model.NodeStatus;
import com.reqforge.ai.prompt.PromptTemplateRenderer;
import com.reqforge.ai.support.JsonOutputParser;
import com.reqforge.ai.support.ModelCallSupport;
import com.reqforge.common.metrics.AgentMetrics;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/**
 * D 组基线协议测试：一次成功直出、一次解析失败和一次模型不可用。
 *
 * <p>问题：D 组若偷偷触发第二次生成，就不再是“单次直出”基线。
 * 不这么做会怎样：C 与 D 的成本、耗时和质量差异无法解释。
 * 如何验证：fake client 统计调用次数，坏响应也必须保持 1 次。
 * 大白话：无论答得好不好，D 组只能交一次卷。</p>
 */
class SingleAgentBaselineNodeTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void validResponseIsReturnedAfterExactlyOneModelCall() {
        AtomicInteger calls = new AtomicInteger();
        ChatModelClient client = (node, messages, jsonMode) -> {
            calls.incrementAndGet();
            return new ModelCompletion(validOutput(), new ModelUsage(17, 23));
        };
        SingleAgentBaselineResult result = newNode(client).execute("用户提交订单后返回编号。");

        assertEquals(NodeStatus.SUCCESS, result.status());
        assertTrue(result.parsedSuccessfully());
        assertFalse(result.parseFailed());
        assertEquals(1, calls.get());
        assertEquals(17, result.usage().promptTokens());
        assertEquals(23, result.usage().generationTokens());
    }

    @Test
    void malformedResponseIsParseFailedWithoutRepairCall() {
        AtomicInteger calls = new AtomicInteger();
        ChatModelClient client = (node, messages, jsonMode) -> {
            calls.incrementAndGet();
            return new ModelCompletion("{\"requirementJson\":", new ModelUsage(5, 2));
        };
        SingleAgentBaselineResult result = newNode(client).execute("查询订单。");

        assertEquals(NodeStatus.FAILED, result.status());
        assertTrue(result.parseFailed());
        assertTrue(result.failureMessage().startsWith("PARSE_FAILED:"));
        assertEquals(1, calls.get());
        assertEquals(5, result.usage().promptTokens());
    }

    @Test
    void unavailableModelIsDegradedWithoutInventingOutput() {
        ChatModelClient client = (node, messages, jsonMode) -> {
            throw new ModelClientException("gateway unavailable", false, 503);
        };
        SingleAgentBaselineResult result = newNode(client).execute("查询订单。");

        assertEquals(NodeStatus.DEGRADED, result.status());
        assertFalse(result.parseFailed());
        assertTrue(result.failureMessage().contains("gateway unavailable"));
        assertFalse(result.parsedSuccessfully());
    }

    private SingleAgentBaselineNode newNode(ChatModelClient client) {
        AgentMetrics metrics = new AgentMetrics(new SimpleMeterRegistry());
        return new SingleAgentBaselineNode(objectMapper, client, new PromptTemplateRenderer(),
                new ModelCallSupport(0, 0), metrics, new JsonOutputParser(objectMapper));
    }

    private String validOutput() {
        ObjectNode output = objectMapper.createObjectNode();
        output.set("requirementJson", objectMapper.createObjectNode());
        output.put("srsText", "# SRS");
        output.put("usecaseCode", "@startuml\n@enduml");
        output.put("flowchartCode", "flowchart TD\nA[开始]");
        return output.toString();
    }
}
