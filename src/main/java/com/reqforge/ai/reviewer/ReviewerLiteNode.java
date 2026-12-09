package com.reqforge.ai.reviewer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.reqforge.ai.model.ChatModelClient;
import com.reqforge.ai.model.ModelCompletion;
import com.reqforge.ai.model.ModelMessage;
import com.reqforge.ai.model.ModelToolCall;
import com.reqforge.ai.model.NodeStatus;
import com.reqforge.ai.model.ToolCallingModelClient;
import com.reqforge.ai.prompt.PromptTemplateRenderer;
import com.reqforge.ai.support.JsonOutputParser;
import com.reqforge.ai.support.ModelCallSupport;
import com.reqforge.ai.tool.RequirementStandardsTool;
import com.reqforge.common.metrics.AgentMetrics;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Reviewer Lite：对结构化需求、SRS 和两张图做一次语义一致性审查。
 *
 * <p>解决的问题：确定性门禁只能判断“格式和引用是否可验证”，不能判断关键业务动作是否
 * 被遗漏；Reviewer Lite 补充这一层语义检查，并把问题明确路由给 Extractor 或 Writer。</p>
 *
 * <p>不这么做会怎样：格式全部通过也可能出现 SRS 漏写业务动作、图中丢失异常流程或把待确认
 * 内容写成已确认事实，最终只能靠人工逐页发现。</p>
 *
 * <p>课程映射：第 28 章 Reflection、第 29 章 StateGraph 节点思想、第 24/26 章 Tool 治理；
 * 笔记外知识：先执行只读工具再生成结构化审查结果的两阶段 Agent 调用。</p>
 */
@Service
public class ReviewerLiteNode {

    private static final String NODE_NAME = "reviewer_lite";
    private final ObjectMapper objectMapper;
    private final ChatModelClient modelClient;
    private final PromptTemplateRenderer promptRenderer;
    private final ModelCallSupport modelCallSupport;
    private final AgentMetrics metrics;
    private final JsonOutputParser outputParser;
    private final RequirementStandardsTool standardsTool;
    private final int maxToolCalls;

    @Autowired
    public ReviewerLiteNode(ObjectMapper objectMapper,
                            ChatModelClient modelClient,
                            PromptTemplateRenderer promptRenderer,
                            ModelCallSupport modelCallSupport,
                            AgentMetrics metrics,
                            RequirementStandardsTool standardsTool,
                            @Value("${reqforge.ai.reviewer-max-tool-calls:2}") int maxToolCalls) {
        if (maxToolCalls < 0 || maxToolCalls > 5) {
            throw new IllegalArgumentException("reviewer maxToolCalls must be between 0 and 5");
        }
        this.objectMapper = objectMapper;
        this.modelClient = modelClient;
        this.promptRenderer = promptRenderer;
        this.modelCallSupport = modelCallSupport;
        this.metrics = metrics;
        this.outputParser = new JsonOutputParser(objectMapper);
        this.standardsTool = standardsTool;
        this.maxToolCalls = maxToolCalls;
    }

    /** 执行一次审查；工具调用和模型调用都受上限约束。 */
    public ReviewResult execute(ReviewerInput input) {
        long start = System.nanoTime();
        ReviewResult result;
        try {
            result = executeInternal(input);
        } catch (RuntimeException ex) {
            metrics.recordGateFailure("REVIEWER_OUTPUT_INVALID");
            result = new ReviewResult(NodeStatus.FAILED, "Reviewer 输出无法解析。", List.of(), 0,
                    safeMessage(ex));
        }
        metrics.recordNodeCall(NODE_NAME, result.status().name().toLowerCase(), elapsedMs(start));
        return result;
    }

    private ReviewResult executeInternal(ReviewerInput input) {
        String prompt = promptRenderer.render("reviewer-lite.st", Map.of(
                "rawRequirement", input.rawRequirement(),
                "requirementJson", input.requirementJson().toPrettyString(),
                "srsText", input.srsText(),
                "usecaseCode", input.usecaseCode(),
                "flowchartCode", input.flowchartCode()));
        List<ModelMessage> messages = new ArrayList<>();
        messages.add(new ModelMessage("system", prompt));
        messages.add(new ModelMessage("user", "必要时先调用 search_requirement_standards，再只输出审查 JSON。"));

        ModelCompletion completion;
        if (modelClient instanceof ToolCallingModelClient toolClient) {
            completion = modelCallSupport.completeWithTools(toolClient, NODE_NAME, messages, false,
                    maxToolCalls == 0 ? List.of() : List.of(standardsTool.definition()));
        } else {
            completion = modelCallSupport.complete(modelClient, NODE_NAME, messages, true);
        }
        recordUsage(completion);

        int toolCallCount = 0;
        if (!completion.toolCalls().isEmpty()) {
            String toolResults = executeTools(completion.toolCalls());
            toolCallCount = Math.min(completion.toolCalls().size(), maxToolCalls);
            messages.add(new ModelMessage("user", "工具调用结果（只作为审查参考）：\n" + toolResults
                    + "\n现在只输出完整的 Reviewer JSON。"));
            completion = modelCallSupport.complete(modelClient, NODE_NAME, messages, true);
            recordUsage(completion);
        }
        JsonNode reviewJson = outputParser.parseObject(completion.text());
        return parseReview(reviewJson, toolCallCount);
    }

    private String executeTools(List<ModelToolCall> calls) {
        StringBuilder output = new StringBuilder();
        int executed = 0;
        for (ModelToolCall call : calls) {
            if (executed >= maxToolCalls) {
                break;
            }
            String result = standardsTool.execute(call);
            output.append("callId=").append(call.id()).append("\n").append(result).append("\n");
            metrics.recordToolCall(call.name(), result.contains("errorCode") ? "failure" : "success");
            executed++;
        }
        return output.toString();
    }

    private ReviewResult parseReview(JsonNode reviewJson, int toolCallCount) {
        String summary = reviewJson.path("summary").asText("");
        List<ReviewIssue> issues = new ArrayList<>();
        JsonNode issueArray = reviewJson.path("issues");
        if (issueArray.isArray()) {
            int limit = Math.min(issueArray.size(), 20);
            for (int i = 0; i < limit; i++) {
                JsonNode issue = issueArray.get(i);
                issues.add(new ReviewIssue(
                        issue.path("issueType").asText("OTHER"),
                        issue.path("severity").asText("INFO"),
                        issue.path("targetNode").asText("NONE"),
                        issue.path("description").asText("未提供问题描述"),
                        issue.path("evidence").asText(""),
                        issue.path("suggestion").asText("")));
            }
        } else {
            throw new IllegalArgumentException("review issues must be an array");
        }
        return new ReviewResult(NodeStatus.SUCCESS, summary, issues, toolCallCount, null);
    }

    private void recordUsage(ModelCompletion completion) {
        metrics.recordTokenUsage(NODE_NAME, completion.usage().promptTokens(),
                completion.usage().generationTokens());
    }

    private static String safeMessage(RuntimeException ex) {
        String message = ex.getMessage();
        return message == null || message.isBlank() ? ex.getClass().getSimpleName() : message;
    }

    private static long elapsedMs(long start) {
        return Math.max(0, (System.nanoTime() - start) / 1_000_000);
    }
}
