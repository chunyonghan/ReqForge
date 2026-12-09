package com.reqforge.ai.reviewer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.reqforge.ai.model.ModelCompletion;
import com.reqforge.ai.model.ModelMessage;
import com.reqforge.ai.model.ModelToolCall;
import com.reqforge.ai.model.ModelToolDefinition;
import com.reqforge.ai.model.ModelUsage;
import com.reqforge.ai.model.ToolCallingModelClient;
import com.reqforge.ai.prompt.PromptTemplateRenderer;
import com.reqforge.ai.support.ModelCallSupport;
import com.reqforge.ai.tool.RequirementStandardsTool;
import com.reqforge.common.metrics.AgentMetrics;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Queue;
import org.junit.jupiter.api.Test;

/** Reviewer Lite 单测：验证普通 JSON 返回与真实 Tool Calling 两条路径。 */
class ReviewerLiteNodeTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final ReviewerInput input = new ReviewerInput(
            "管理员可以提交需求。",
            objectMapper.createObjectNode().set("functionalRequirements", objectMapper.createArrayNode()),
            "# SRS\n管理员可以提交需求。",
            "@startuml\n@enduml",
            "flowchart TD\nA[提交]");

    @Test
    void plainJsonReviewReturnsIssues() {
        FakeToolClient client = new FakeToolClient(new ModelCompletion(
                "{\"summary\":\"发现图遗漏\",\"issues\":[{"
                        + "\"issueType\":\"MISSING_ACTION\",\"severity\":\"ERROR\","
                        + "\"targetNode\":\"WRITER\",\"description\":\"图遗漏提交动作\","
                        + "\"evidence\":\"管理员可以提交需求。\",\"suggestion\":\"补充用例\"}]}\n",
                new ModelUsage(10, 8)));
        ReviewerLiteNode node = node(client);

        ReviewResult result = node.execute(input);

        assertTrue(result.succeeded());
        assertEquals(1, result.blockingIssues().size());
        assertTrue(result.issues().get(0).targetsWriter());
    }

    @Test
    void toolCallIsExecutedBeforeFinalReviewJson() {
        FakeToolClient client = new FakeToolClient(
                new ModelCompletion("", ModelUsage.empty(), List.of(new ModelToolCall(
                        "call-1", RequirementStandardsTool.NAME, "{\"query\":\"需求\"}"))),
                new ModelCompletion("{\"summary\":\"通过\",\"issues\":[]}", ModelUsage.empty()));
        ReviewerLiteNode node = node(client);

        ReviewResult result = node.execute(input);

        assertTrue(result.succeeded());
        assertEquals(1, result.toolCallCount());
        assertEquals(2, client.calls);
    }

    private ReviewerLiteNode node(FakeToolClient client) {
        return new ReviewerLiteNode(objectMapper, client, new PromptTemplateRenderer(),
                new ModelCallSupport(0, 0), new AgentMetrics(new SimpleMeterRegistry()),
                new RequirementStandardsTool(objectMapper), 2);
    }

    private static final class FakeToolClient implements ToolCallingModelClient {
        private final Queue<ModelCompletion> responses = new ArrayDeque<>();
        private int calls;

        private FakeToolClient(ModelCompletion... responses) {
            this.responses.addAll(List.of(responses));
        }

        @Override
        public ModelCompletion complete(String nodeName, List<ModelMessage> messages, boolean jsonMode) {
            calls++;
            return next();
        }

        @Override
        public ModelCompletion completeWithTools(String nodeName, List<ModelMessage> messages,
                                                 boolean jsonMode, List<ModelToolDefinition> tools) {
            calls++;
            return next();
        }

        private ModelCompletion next() {
            ModelCompletion response = responses.poll();
            if (response == null) {
                throw new IllegalStateException("no fake model response");
            }
            return response;
        }
    }
}
