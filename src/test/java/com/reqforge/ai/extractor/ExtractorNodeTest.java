package com.reqforge.ai.extractor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.reqforge.ai.model.ChatModelClient;
import com.reqforge.ai.model.ModelClientException;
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
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

/**
 * Extractor 的协议测试：结构错误回炉、成功收敛和模型不可用降级。
 *
 * <p>问题：只测 JSON Schema 会漏掉“节点确实调用修复 Prompt”的行为。
 * 不这么做会怎样：代码可能只返回失败，却没有实现有限修复闭环。
 * 如何验证：fake client 用固定序列模拟首轮错误、第二轮正确，并断言调用次数和轮次。
 * 大白话：先喂一份填错的表，再喂一份改好的表，看系统是否按错误清单重做。</p>
 * <p>学习映射：第 28 章 Reflection；笔记外知识：用捕获的请求验证审核意见确实发送给模型。</p>
 */
class ExtractorNodeTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void invalidFirstOutputIsRepairedAndThenPassesGate() throws Exception {
        JsonNode valid = fixture("valid-requirement.json");
        ObjectNode invalid = valid.deepCopy();
        invalid.remove("acceptanceCriteria");
        SequenceClient client = new SequenceClient(List.of(
                completion(invalid.toString()), completion(valid.toString())));
        ExtractorNode node = newNode(client);

        ExtractorResult result = node.execute(rawRequirement());

        assertEquals(NodeStatus.SUCCESS, result.status());
        assertEquals(1, result.repairRounds());
        assertEquals(2, client.calls());
        assertTrue(result.gateResult().passed());
    }

    @Test
    void unavailableModelIsReportedAsDegradedAfterNoRetryableRetry() {
        ChatModelClient client = (node, messages, jsonMode) -> {
            throw new ModelClientException("key missing", false, 401);
        };
        ExtractorNode node = newNode(client);

        ExtractorResult result = node.execute("管理员提交需求");

        assertEquals(NodeStatus.DEGRADED, result.status());
        assertTrue(result.failureMessage().contains("key missing"));
    }

    /** 审核意见只能作为建议，不能进入原文使一条虚构的 sourceQuote 通过门禁。 */
    @Test
    void semanticRepairPreservesOriginalSourceAndCarriesFeedbackAcrossGateRetries() throws Exception {
        JsonNode valid = fixture("valid-requirement.json");
        ObjectNode previous = valid.deepCopy();
        ((ObjectNode) previous.path("actors").get(0)).put("description", "旧角色说明");
        ObjectNode fabricated = valid.deepCopy();
        ((ObjectNode) fabricated.path("functionalRequirements").get(0))
                .put("sourceQuote", "审核建议不是原文");
        ReviewIssue issue = new ReviewIssue("MISSING_ACTION", "ERROR", "EXTRACTOR",
                "核对提交动作", "审核建议不是原文", "只按原文补齐");
        SequenceClient client = new SequenceClient(List.of(
                completion(fabricated.toString()), completion(valid.toString())));

        ExtractorResult result = newNode(client).repair(rawRequirement(), previous, List.of(issue));

        assertEquals(NodeStatus.SUCCESS, result.status());
        assertEquals(1, result.repairRounds());
        assertEquals(2, client.calls());
        assertTrue(client.prompt(0).contains("旧角色说明"));
        assertTrue(client.prompt(0).contains("核对提交动作"));
        assertTrue(client.prompt(0).contains("语义审查意见"));
        assertTrue(client.prompt(1).contains("SOURCE_QUOTE_NOT_FOUND"));
        assertTrue(client.prompt(1).contains("核对提交动作"));
    }

    /** 语义回流仍服从节点自己的门禁修复预算，错误持续存在时必须终止。 */
    @Test
    void semanticRepairStopsWhenLocalGateBudgetIsExhausted() throws Exception {
        JsonNode previous = fixture("valid-requirement.json");
        ObjectNode invalid = previous.deepCopy();
        invalid.remove("acceptanceCriteria");
        SequenceClient client = new SequenceClient(java.util.Collections.nCopies(
                3, completion(invalid.toString())));
        ReviewIssue issue = new ReviewIssue("MISSING_ACTION", "ERROR", "EXTRACTOR",
                "补齐验收条件", "管理员可以提交需求", "核对原文");

        ExtractorResult result = newNode(client).repair(rawRequirement(), previous, List.of(issue));

        assertEquals(NodeStatus.FAILED, result.status());
        assertEquals(2, result.repairRounds());
        assertEquals(3, client.calls());
    }

    private ExtractorNode newNode(ChatModelClient client) {
        AgentMetrics metrics = new AgentMetrics(new SimpleMeterRegistry());
        DefaultQualityGateService gate = new DefaultQualityGateService(
                new JsonSchemaRequirementValidator("classpath:contract/requirement-schema.json"),
                source -> Optional.empty(), new MermaidPrechecker(), metrics);
        return new ExtractorNode(objectMapper, client, gate, new PromptTemplateRenderer(),
                new ModelCallSupport(0, 0), metrics, 2, new JsonOutputParser(objectMapper));
    }

    private JsonNode fixture(String name) throws IOException {
        return objectMapper.readTree(new ClassPathResource("fixtures/" + name).getInputStream());
    }

    private String rawRequirement() throws IOException {
        return new String(new ClassPathResource("fixtures/raw-requirement.txt").getInputStream().readAllBytes(),
                StandardCharsets.UTF_8);
    }

    private static ModelCompletion completion(String text) {
        return new ModelCompletion(text, new ModelUsage(11, 7));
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
