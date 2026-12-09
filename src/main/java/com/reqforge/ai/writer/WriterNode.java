package com.reqforge.ai.writer;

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
 * Writer：结构化需求 -> SRS 文本 + PlantUML 用例图 + Mermaid 流程图。
 *
 * <p>解决问题：让文档和图都从同一个 requirementJson 生成，并把图代码送入真实门禁。
 * 不这么做会怎样：SRS、用例图和流程图可能各自“自由发挥”，彼此不一致，错误也无法定位到 Writer。
 * 如何验证：fake model 返回合法三件套时通过；返回错误图后只按门禁反馈修复，且轮次不超过上限。
 * 大白话：Writer 把同一份需求表翻译成文档和两张图，并先让程序检查图能不能解析。</p>
 *
 * <p>学习映射：课程第 10/12 章 Prompt 模板与版本化、第 24/26 章工具校验和统一错误。
 * 第 28 章 Reflection 对应 Reviewer 意见回传。笔记外知识：多产物节点的局部修复，
 * 上游需求变化后的产物同步，以及图代码安全边界。</p>
 */
@Service
public class WriterNode {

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
    public WriterNode(ObjectMapper objectMapper,
                      ChatModelClient modelClient,
                      QualityGateService qualityGate,
                      PromptTemplateRenderer promptRenderer,
                      ModelCallSupport modelCallSupport,
                      AgentMetrics metrics,
                      @Value("${reqforge.ai.writer-repair-rounds:2}") int maxRepairRounds) {
        this(objectMapper, modelClient, qualityGate, promptRenderer, modelCallSupport, metrics, maxRepairRounds,
                new JsonOutputParser(objectMapper));
    }

    WriterNode(ObjectMapper objectMapper,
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

    /** 执行 Writer；门禁失败时只把图错误回传给 Writer 修复。 */
    public WriterResult execute(JsonNode requirementJson) {
        return run(requirementJson, null, List.of());
    }

    /**
     * Reviewer 回流时保留旧文档与两张图，明确告诉模型哪些地方需要改。
     * 如果 Extractor 刚修订了需求，以传入的最新 requirementJson 为准同步相关产物；
     * 不把旧 SRS 当成事实来源。每次修复之后仍执行图门禁，不能用语义意见绕开语法校验。
     */
    public WriterResult repair(JsonNode requirementJson, WriterResult previous,
                               List<ReviewIssue> reviewIssues) {
        Objects.requireNonNull(previous, "previous writer result must not be null");
        return run(requirementJson, previous, List.copyOf(reviewIssues));
    }

    private WriterResult run(JsonNode requirementJson, WriterResult previous,
                             List<ReviewIssue> reviewIssues) {
        long start = System.nanoTime();
        WriterResult result;
        if (requirementJson == null || !requirementJson.isObject()) {
            GateResult gate = new GateResult(List.of(new GateIssue(
                    "SCHEMA_INVALID", GateIssue.Severity.ERROR, "$.requirementJson",
                    "Writer 输入不是 JSON 对象。", "结构化需求 JSON 对象",
                    requirementJson == null ? null : requirementJson.getNodeType().name(),
                    "先让 Extractor 输出并通过 Schema 门禁。")));
            result = new WriterResult(NodeStatus.FAILED, null, null, null, gate, 0,
                    "requirementJson is not an object");
        } else {
            result = executeWithRepairs(requirementJson, previous, reviewIssues);
        }
        metrics.recordNodeCall("writer", result.status().name().toLowerCase(), elapsedMs(start));
        return result;
    }

    private WriterResult executeWithRepairs(JsonNode requirementJson, WriterResult previous,
                                            List<ReviewIssue> reviewIssues) {
        String srsText = previous == null ? null : previous.srsText();
        String usecaseCode = previous == null ? null : previous.usecaseCode();
        String flowchartCode = previous == null ? null : previous.flowchartCode();
        GateResult lastGate = null;
        List<GateIssue> feedback = List.of();

        for (int round = 0; round <= maxRepairRounds; round++) {
            try {
                if (round == 0 && previous == null) {
                    srsText = callSingle("writer-srs.st", "srsText", requirementJson);
                    usecaseCode = callSingle("writer-usecase.st", "usecaseCode", requirementJson);
                    flowchartCode = callSingle("writer-flowchart.st", "flowchartCode", requirementJson);
                } else {
                    JsonNode repaired = callRepair(requirementJson, srsText, usecaseCode, flowchartCode,
                            feedback, reviewIssues);
                    srsText = outputParser.requiredText(repaired, "srsText");
                    usecaseCode = outputParser.requiredText(repaired, "usecaseCode");
                    flowchartCode = outputParser.requiredText(repaired, "flowchartCode");
                }
                lastGate = qualityGate.validateDiagrams(usecaseCode, flowchartCode);
                if (lastGate.passed()) {
                    return new WriterResult(NodeStatus.SUCCESS, srsText, usecaseCode, flowchartCode,
                            lastGate, round, null);
                }
                feedback = lastGate.issues();
            } catch (ModelClientException ex) {
                metrics.recordGateFailure("MODEL_CALL_FAILED");
                return new WriterResult(NodeStatus.DEGRADED, srsText, usecaseCode, flowchartCode,
                        lastGate, round, ex.getMessage());
            } catch (RuntimeException ex) {
                feedback = List.of(NodeIssueFactory.outputInvalid("$.writerOutput", ex));
                lastGate = new GateResult(feedback);
                if (round == maxRepairRounds) {
                    return failed(srsText, usecaseCode, flowchartCode, lastGate, round, ex.getMessage());
                }
            }
        }
        return failed(srsText, usecaseCode, flowchartCode, lastGate, maxRepairRounds,
                "Writer 修复轮次耗尽。");
    }

    private String callSingle(String templateName, String fieldName,
                              JsonNode requirementJson) {
        String prompt = promptRenderer.render(templateName,
                Map.of("requirementJson", requirementJson.toPrettyString()));
        ModelCompletion completion = modelCallSupport.complete(modelClient, "writer",
                List.of(new ModelMessage("system", prompt),
                        new ModelMessage("user", "只输出包含字段 " + fieldName + " 的 JSON 对象。")), true);
        metrics.recordTokenUsage("writer", completion.usage().promptTokens(), completion.usage().generationTokens());
        JsonNode object = outputParser.parseObject(completion.text());
        return outputParser.requiredText(object, fieldName);
    }

    private JsonNode callRepair(JsonNode requirementJson, String srsText, String usecaseCode,
                                String flowchartCode, List<GateIssue> feedback,
                                List<ReviewIssue> reviewIssues) {
        String prompt = promptRenderer.render("writer-repair.st", Map.of(
                "requirementJson", requirementJson.toPrettyString(),
                "srsText", valueOrNull(srsText),
                "usecaseCode", valueOrNull(usecaseCode),
                "flowchartCode", valueOrNull(flowchartCode),
                "gateIssues", issueFormatter.format(feedback),
                "reviewIssues", objectMapper.valueToTree(reviewIssues).toPrettyString()));
        ModelCompletion completion = modelCallSupport.complete(modelClient, "writer",
                List.of(new ModelMessage("system", prompt),
                        new ModelMessage("user", "只输出完整的 srsText、usecaseCode、flowchartCode JSON 对象。")), true);
        metrics.recordTokenUsage("writer", completion.usage().promptTokens(), completion.usage().generationTokens());
        return outputParser.parseObject(completion.text());
    }

    private WriterResult failed(String srsText, String usecaseCode, String flowchartCode,
                                GateResult gate, int rounds, String message) {
        if (gate != null) {
            gate.issues().stream().map(GateIssue::ruleId).distinct().forEach(metrics::recordGateFailure);
        }
        return new WriterResult(NodeStatus.FAILED, srsText, usecaseCode, flowchartCode, gate, rounds, message);
    }

    private static String valueOrNull(String value) {
        return value == null ? "null" : value;
    }

    private static long elapsedMs(long start) {
        return Math.max(0, (System.nanoTime() - start) / 1_000_000);
    }
}
