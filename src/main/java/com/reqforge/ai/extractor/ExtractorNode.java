package com.reqforge.ai.extractor;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.reqforge.ai.model.ChatModelClient;
import com.reqforge.ai.model.ModelClientException;
import com.reqforge.ai.model.ModelCompletion;
import com.reqforge.ai.model.ModelMessage;
import com.reqforge.ai.model.NodeStatus;
import com.reqforge.ai.prompt.PromptTemplateRenderer;
import com.reqforge.ai.reviewer.ReviewIssue;
import com.reqforge.ai.support.JsonOutputParser;
import com.reqforge.ai.support.ModelCallSupport;
import com.reqforge.ai.support.NodeIssueFactory;
import com.reqforge.common.metrics.AgentMetrics;
import com.reqforge.service.gate.GateIssue;
import com.reqforge.service.gate.GateIssueFormatter;
import com.reqforge.service.gate.GateResult;
import com.reqforge.service.gate.QualityGateService;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Extractor：自然语言需求 -> 结构化 requirementJson，并在每轮输出后立即过门禁。
 *
 * <p>解决问题：把模型的自由文本输出收敛为冻结 JSON Schema，并让错误回到同一个节点修复。
 * 不这么做会怎样：Writer 会消费不稳定字段，缺失、重复 ID 和错误引用会一路传到最终产物。
 * 如何验证：用 fake model 返回“首轮错误、修复轮正确”的序列，断言最多修复 2 轮且最终通过门禁。
 * 大白话：Extractor 先把需求整理成表格，表格不合格就让它自己按错误清单重填。</p>
 *
 * <p>学习映射：课程第 6/13 章结构化输出、第 10/12 章 Prompt 模板与版本化、第 8 章超时降级。
 * 笔记外知识：节点级有限修复循环和模型输出协议错误分类；第 28 章 Reflection 对应
 * Reviewer 回流时携带旧产物和修改意见，语义意见与确定性门禁错误分别传递。</p>
 */
@Service
public class ExtractorNode {

    private final ObjectMapper objectMapper;
    private final ChatModelClient modelClient;
    private final QualityGateService qualityGate;
    private final PromptTemplateRenderer promptRenderer;
    private final ModelCallSupport modelCallSupport;
    private final AgentMetrics metrics;
    private final JsonOutputParser outputParser;
    private final GateIssueFormatter issueFormatter = new GateIssueFormatter();
    private final int maxRepairRounds;

    @Autowired
    public ExtractorNode(ObjectMapper objectMapper,
                         ChatModelClient modelClient,
                         QualityGateService qualityGate,
                         PromptTemplateRenderer promptRenderer,
                         ModelCallSupport modelCallSupport,
                         AgentMetrics metrics,
                         @Value("${reqforge.ai.extractor-repair-rounds:2}") int maxRepairRounds) {
        this(objectMapper, modelClient, qualityGate, promptRenderer, modelCallSupport, metrics, maxRepairRounds,
                new JsonOutputParser(objectMapper));
    }

    ExtractorNode(ObjectMapper objectMapper,
                  ChatModelClient modelClient,
                  QualityGateService qualityGate,
                  PromptTemplateRenderer promptRenderer,
                  ModelCallSupport modelCallSupport,
                  AgentMetrics metrics,
                  int maxRepairRounds,
                  JsonOutputParser outputParser) {
        if (maxRepairRounds < 0) {
            throw new IllegalArgumentException("maxRepairRounds must not be negative");
        }
        this.objectMapper = objectMapper;
        this.modelClient = modelClient;
        this.qualityGate = qualityGate;
        this.promptRenderer = promptRenderer;
        this.modelCallSupport = modelCallSupport;
        this.metrics = metrics;
        this.maxRepairRounds = maxRepairRounds;
        this.outputParser = outputParser;
    }

    /**
     * 执行一次 Extractor；失败结果保留最后一次门禁问题，供 Graph 或 API 展示。
     */
    public ExtractorResult execute(String rawRequirement) {
        return run(rawRequirement, null, List.of());
    }

    /**
     * Reviewer 指出需求遗漏、无依据确认等问题时，基于上一版 JSON 定向修复。
     * 原始需求仍是事实来源；不能把审核意见拼进原文，否则 sourceQuote 门禁会错误放行。
     * 首次语义修复由工作流计入回流轮次，随后产生的结构错误仍受本节点修复上限约束。
     */
    public ExtractorResult repair(String rawRequirement, JsonNode previousRequirement,
                                  List<ReviewIssue> reviewIssues) {
        Objects.requireNonNull(previousRequirement, "previousRequirement must not be null");
        return run(rawRequirement, previousRequirement, List.copyOf(reviewIssues));
    }

    private ExtractorResult run(String rawRequirement, JsonNode previousRequirement,
                                List<ReviewIssue> reviewIssues) {
        long start = System.nanoTime();
        ExtractorResult result;
        if (rawRequirement == null || rawRequirement.isBlank()) {
            GateResult gate = new GateResult(List.of(new GateIssue(
                    "SOURCE_TEXT_MISSING", GateIssue.Severity.ERROR, "$.sourceText",
                    "原始需求文本为空。", "非空原始需求文本", rawRequirement,
                    "提交原始需求文本后再执行 Extractor。")));
            result = new ExtractorResult(NodeStatus.FAILED, null, gate, 0, "rawRequirement is blank");
        } else {
            result = executeWithRepairs(rawRequirement, previousRequirement, reviewIssues);
        }
        metrics.recordNodeCall("extractor", result.status().name().toLowerCase(), elapsedMs(start));
        return result;
    }

    private ExtractorResult executeWithRepairs(String rawRequirement, JsonNode previousRequirement,
                                               List<ReviewIssue> reviewIssues) {
        JsonNode candidate = previousRequirement;
        GateResult lastGate = null;
        List<GateIssue> feedback = List.of();
        for (int round = 0; round <= maxRepairRounds; round++) {
            try {
                ModelCompletion completion = modelCallSupport.complete(modelClient, "extractor",
                        messagesFor(round, rawRequirement, candidate, feedback, reviewIssues), true);
                metrics.recordTokenUsage("extractor", completion.usage().promptTokens(),
                        completion.usage().generationTokens());
                try {
                    candidate = outputParser.parseObject(completion.text());
                } catch (RuntimeException parseError) {
                    feedback = List.of(NodeIssueFactory.outputInvalid("$.requirementJson", parseError));
                    lastGate = new GateResult(feedback);
                    if (round == maxRepairRounds) {
                        return failed(candidate, lastGate, round, parseError.getMessage());
                    }
                    continue;
                }
                lastGate = qualityGate.validateRequirements(rawRequirement, candidate);
                if (lastGate.passed()) {
                    return new ExtractorResult(NodeStatus.SUCCESS, candidate, lastGate, round, null);
                }
                feedback = lastGate.issues();
            } catch (ModelClientException ex) {
                metrics.recordGateFailure("MODEL_CALL_FAILED");
                return new ExtractorResult(NodeStatus.DEGRADED, candidate, lastGate,
                        round, ex.getMessage());
            }
        }
        return failed(candidate, lastGate, maxRepairRounds, "Extractor 修复轮次耗尽。");
    }

    private List<ModelMessage> messagesFor(int round, String rawRequirement,
                                           JsonNode candidate, List<GateIssue> feedback,
                                           List<ReviewIssue> reviewIssues) {
        if (round == 0 && candidate == null && reviewIssues.isEmpty()) {
            String system = promptRenderer.render("extractor-system.st",
                    Map.of("rawRequirement", rawRequirement));
            return List.of(new ModelMessage("system", system),
                    new ModelMessage("user", "请只输出符合约定的 JSON 对象，不要输出 Markdown 代码围栏。"));
        }
        String repair = promptRenderer.render("extractor-repair.st", Map.of(
                "rawRequirement", rawRequirement,
                "candidateJson", candidate == null ? "null" : candidate.toPrettyString(),
                "gateIssues", issueFormatter.format(feedback),
                "reviewIssues", objectMapper.valueToTree(reviewIssues).toPrettyString()));
        return List.of(new ModelMessage("system", repair),
                new ModelMessage("user", "请按错误清单修复后只输出完整 JSON 对象。"));
    }

    private ExtractorResult failed(JsonNode candidate, GateResult gate, int rounds, String message) {
        if (gate != null) {
            gate.issues().stream().map(GateIssue::ruleId).distinct().forEach(metrics::recordGateFailure);
        }
        return new ExtractorResult(NodeStatus.FAILED, candidate, gate, rounds, message);
    }

    private static long elapsedMs(long start) {
        return Math.max(0, (System.nanoTime() - start) / 1_000_000);
    }
}
