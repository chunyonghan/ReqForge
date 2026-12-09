package com.reqforge.ai.writer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.reqforge.ai.model.ChatModelClient;
import com.reqforge.ai.model.ModelCompletion;
import com.reqforge.ai.model.ModelMessage;
import com.reqforge.ai.model.ModelUsage;
import com.reqforge.ai.model.NodeStatus;
import com.reqforge.ai.prompt.PromptTemplateRenderer;
import com.reqforge.ai.reviewer.ReviewIssue;
import com.reqforge.ai.support.JsonOutputParser;
import com.reqforge.ai.support.ModelCallSupport;
import com.reqforge.common.metrics.AgentMetrics;
import com.reqforge.service.gate.DefaultQualityGateService;
import com.reqforge.service.gate.JsonSchemaRequirementValidator;
import com.reqforge.service.gate.MermaidPrechecker;
import com.reqforge.service.gate.GateResult;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

/**
 * Writer 的三产物测试：图错误和语义意见都必须带上下文修复，且受节点预算约束。
 * 学习映射：第 28 章 Reflection；笔记外知识：捕获模型请求，防止测试只验证“重试了”而没验证“改什么”。
 */
class WriterNodeTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void diagramErrorsTriggerBoundedWriterRepair() throws Exception {
        JsonNode requirement = fixture("valid-requirement.json");
        SequenceClient client = new SequenceClient(List.of(
                completion("{\"srsText\":\"# SRS\\n\\n正文\"}"),
                completion("{\"usecaseCode\":\"@startuml\\nAlice -> Bob\\n@enduml\"}"),
                completion("{\"flowchartCode\":\"flowchart TD\\nA[开始] -->\"}"),
                completion("{\"srsText\":\"# SRS\\n\\n正文\",\"usecaseCode\":\"@startuml\\nAlice -> Bob\\n@enduml\",\"flowchartCode\":\"flowchart TD\\nA[开始] --> B[结束]\"}")));
        WriterNode node = newNode(client);

        WriterResult result = node.execute(requirement);

        assertEquals(NodeStatus.SUCCESS, result.status());
        assertEquals(1, result.repairRounds());
        assertEquals(4, client.calls());
        assertTrue(result.gateResult().passed());
    }

    /** 第一次语义修复引入图错误时，下一轮必须同时保留审核意见和新增的门禁错误。 */
    @Test
    void semanticRepairUsesPreviousArtifactsAndKeepsFeedbackDuringGateRetry() throws Exception {
        ReviewIssue issue = new ReviewIssue("MISSING_ACTION", "ERROR", "WRITER",
                "遗漏提交动作", "管理员提交需求", "补充提交用例");
        SequenceClient client = new SequenceClient(List.of(
                completion(writerOutput("flowchart TD\nA[提交] -->")),
                completion(writerOutput("flowchart TD\nA[提交] --> B[完成]"))));

        WriterResult result = newNode(client).repair(fixture("valid-requirement.json"),
                previous(), List.of(issue));

        assertEquals(NodeStatus.SUCCESS, result.status());
        assertEquals(1, result.repairRounds());
        assertEquals(2, client.calls());
        assertTrue(client.prompt(0).contains("旧版SRS供定向修复"));
        assertTrue(client.prompt(0).contains("遗漏提交动作"));
        assertTrue(client.prompt(0).contains("FR-001"));
        assertTrue(client.prompt(1).contains("MERMAID"));
        assertTrue(client.prompt(1).contains("遗漏提交动作"));
    }

    /** 持续产生坏图时最多再修复两轮，不能因来自 Reviewer 而变成无限重试。 */
    @Test
    void semanticRepairStopsWhenDiagramBudgetIsExhausted() throws Exception {
        SequenceClient client = new SequenceClient(java.util.Collections.nCopies(3,
                completion(writerOutput("flowchart TD\nA[提交] -->"))));
        ReviewIssue issue = new ReviewIssue("MISSING_ACTION", "ERROR", "WRITER",
                "遗漏提交动作", "管理员提交需求", "补充提交用例");

        WriterResult result = newNode(client).repair(fixture("valid-requirement.json"),
                previous(), List.of(issue));

        assertEquals(NodeStatus.FAILED, result.status());
        assertEquals(2, result.repairRounds());
        assertEquals(3, client.calls());
    }

    private WriterResult previous() {
        return new WriterResult(NodeStatus.SUCCESS, "旧版SRS供定向修复",
                "@startuml\nactor 管理员\n@enduml", "flowchart TD\nA[开始]",
                new GateResult(List.of()), 0, null);
    }

    private String writerOutput(String flowchart) {
        return objectMapper.createObjectNode().put("srsText", "# 修复后的SRS")
                .put("usecaseCode", "@startuml\nactor 管理员\n@enduml")
                .put("flowchartCode", flowchart).toString();
    }

    private WriterNode newNode(ChatModelClient client) {
        AgentMetrics metrics = new AgentMetrics(new SimpleMeterRegistry());
        DefaultQualityGateService gate = new DefaultQualityGateService(
                new JsonSchemaRequirementValidator("classpath:contract/requirement-schema.json"),
                source -> Optional.empty(), new MermaidPrechecker(), metrics);
        return new WriterNode(objectMapper, client, gate, new PromptTemplateRenderer(),
                new ModelCallSupport(0, 0), metrics, 2, new JsonOutputParser(objectMapper));
    }

    private JsonNode fixture(String name) throws IOException {
        return objectMapper.readTree(new ClassPathResource("fixtures/" + name).getInputStream());
    }

    private static ModelCompletion completion(String text) {
        return new ModelCompletion(text, new ModelUsage(10, 10));
    }

    private static final class SequenceClient implements ChatModelClient {
        private final Deque<ModelCompletion> responses;
        private final List<List<ModelMessage>> requests = new ArrayList<>();
        private int calls;

        private SequenceClient(List<ModelCompletion> responses) {
            this.responses = new ArrayDeque<>(responses);
        }

        @Override
        public ModelCompletion complete(String nodeName, List<ModelMessage> messages, boolean jsonMode) {
            calls++;
            requests.add(List.copyOf(messages));
            return responses.removeFirst();
        }

        private String prompt(int index) {
            return requests.get(index).get(0).content();
        }

        private int calls() {
            return calls;
        }
    }
}
