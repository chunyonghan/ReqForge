package com.reqforge.ai.evaluation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.reqforge.ai.model.ChatModelClient;
import com.reqforge.ai.model.ModelCompletion;
import com.reqforge.ai.model.ModelMessage;
import com.reqforge.ai.model.ModelUsage;
import com.reqforge.ai.model.NodeStatus;
import com.reqforge.ai.prompt.PromptTemplateRenderer;
import com.reqforge.ai.support.JsonOutputParser;
import com.reqforge.ai.support.ModelCallSupport;
import com.reqforge.common.metrics.AgentMetrics;
import com.reqforge.service.gate.GateInput;
import com.reqforge.service.gate.GateIssue;
import com.reqforge.service.gate.GateResult;
import com.reqforge.service.gate.QualityGateService;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * A/B 组协议测试。
 *
 * <p>问题：A/B 的实验边界如果只写在脚本里，很容易在重构时意外加入修复。
 * 不这么做会怎样：A 组可能偷偷跑门禁，B 组可能把门禁错误反馈给模型。
 * 如何验证：固定四个模型响应，断言两组都只调用四次；A 不调用门禁，B 只调用两次门禁。
 * 大白话：两组都答一遍，B 只多收一张质检单，谁也不能重答。</p>
 */
class BaselinePipelineNodeTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void groupAGeneratesFourArtifactsWithoutCallingGate() {
        GateSpy gate = new GateSpy();
        SequenceClient client = new SequenceClient(responses());

        BaselinePipelineResult result = newNode(client, gate)
                .execute("用户提交订单后返回订单编号。", EvaluationPipelineMode.A_NO_GATE);

        assertEquals("A", result.group());
        assertEquals(NodeStatus.SUCCESS, result.status());
        assertTrue(result.parsedSuccessfully());
        assertFalse(result.gatesChecked());
        assertEquals(4, result.modelCallCount());
        assertEquals(4, client.calls());
        assertEquals(0, gate.requirementCalls);
        assertEquals(0, gate.diagramCalls);
    }

    @Test
    void groupBReportsGateIssuesWithoutRepairing() {
        GateSpy gate = new GateSpy();
        SequenceClient client = new SequenceClient(responses());

        BaselinePipelineResult result = newNode(client, gate)
                .execute("用户提交订单后返回订单编号。", EvaluationPipelineMode.B_GATE_REPORT_ONLY);

        assertEquals("B", result.group());
        assertEquals(NodeStatus.SUCCESS, result.status());
        assertTrue(result.parsedSuccessfully());
        assertTrue(result.gatesChecked());
        assertFalse(result.gatesPassed());
        assertEquals(4, result.modelCallCount());
        assertEquals(4, client.calls());
        assertEquals(1, gate.requirementCalls);
        assertEquals(1, gate.diagramCalls);
    }

    @Test
    void malformedExtractorOutputStopsPipelineAndDoesNotRepair() {
        GateSpy gate = new GateSpy();
        SequenceClient client = new SequenceClient(List.of(
                new ModelCompletion("not-json", new ModelUsage(3, 2))));

        BaselinePipelineResult result = newNode(client, gate)
                .execute("查询订单。", EvaluationPipelineMode.A_NO_GATE);

        assertEquals(NodeStatus.FAILED, result.status());
        assertTrue(result.parseFailed());
        assertEquals(1, result.modelCallCount());
        assertEquals(1, client.calls());
        assertEquals(0, gate.requirementCalls);
        assertEquals(0, gate.diagramCalls);
    }

    private BaselinePipelineNode newNode(ChatModelClient client, GateSpy gate) {
        AgentMetrics metrics = new AgentMetrics(new SimpleMeterRegistry());
        return new BaselinePipelineNode(objectMapper, client, gate,
                new PromptTemplateRenderer(), new ModelCallSupport(0, 0), metrics,
                new JsonOutputParser(objectMapper));
    }

    private List<ModelCompletion> responses() {
        return List.of(
                new ModelCompletion("{}", new ModelUsage(10, 5)),
                new ModelCompletion("{\"srsText\":\"# SRS\"}", new ModelUsage(8, 3)),
                new ModelCompletion("{\"usecaseCode\":\"@startuml\\n@enduml\"}", new ModelUsage(8, 3)),
                new ModelCompletion("{\"flowchartCode\":\"flowchart TD\\nA[开始]\"}", new ModelUsage(8, 3))
        );
    }

    private static final class SequenceClient implements ChatModelClient {
        private final Deque<ModelCompletion> responses;
        private int calls;

        private SequenceClient(List<ModelCompletion> responses) {
            this.responses = new ArrayDeque<>(responses);
        }

        @Override
        public ModelCompletion complete(String nodeName, List<ModelMessage> messages, boolean jsonMode) {
            calls++;
            return responses.removeFirst();
        }

        private int calls() {
            return calls;
        }
    }

    private static final class GateSpy implements QualityGateService {
        private int requirementCalls;
        private int diagramCalls;

        @Override
        public GateResult validate(GateInput input) {
            throw new AssertionError("A/B baseline must not call combined validate");
        }

        @Override
        public GateResult validateRequirements(String rawRequirement,
                                               com.fasterxml.jackson.databind.JsonNode requirementJson) {
            requirementCalls++;
            return failedGate("SCHEMA_INVALID");
        }

        @Override
        public GateResult validateDiagrams(String usecaseCode, String flowchartCode) {
            diagramCalls++;
            return failedGate("PLANTUML_SYNTAX_INVALID");
        }

        private GateResult failedGate(String ruleId) {
            return new GateResult(List.of(new GateIssue(ruleId, GateIssue.Severity.ERROR,
                    "$.test", "test gate issue", "valid", "invalid", "fix")));
        }
    }
}
