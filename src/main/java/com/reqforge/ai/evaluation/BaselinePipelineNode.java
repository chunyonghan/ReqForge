package com.reqforge.ai.evaluation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import com.reqforge.service.gate.GateResult;
import com.reqforge.service.gate.QualityGateService;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

/**
 * A/B 组的一次性 Extractor -> Writer 评测节点。
 *
 * <p>解决问题：为回归评测提供两个逐级对照组。A 组观察“只拆分节点”的原始产出，B 组观察
 * 在同样产出之后加入确定性门禁、但不允许修复的变化。不这么做会怎样：C 组完整闭环的
 * 改善无法拆解，也无法说明门禁发现了多少问题。如何验证：A/B 都固定为 1 次 Extractor
 * 加 3 次 Writer 调用；A 不调用 QualityGateService，B 只调用一次需求门禁和一次图门禁。
 * 大白话：两组都只交一次卷，B 组多一道质检，但质检不让模型返工。</p>
 *
 * <p>学习映射：课程第 28/29 章工作流编排；第 22 章的评测意识可迁移到此处。
 * 笔记外知识：生成工作流的对照实验，把“报告错误”和“修复错误”区分为不同机制。</p>
 */
@Service
// 学习映射：第 8 章配置隔离。日常运行不实例化实验节点，启用 evaluation 后再参与评测。
@Profile("evaluation")
public class BaselinePipelineNode {

    private final ChatModelClient modelClient;
    private final QualityGateService qualityGate;
    private final PromptTemplateRenderer promptRenderer;
    private final ModelCallSupport modelCallSupport;
    private final AgentMetrics metrics;
    private final JsonOutputParser outputParser;

    @Autowired
    public BaselinePipelineNode(ObjectMapper objectMapper,
                                ChatModelClient modelClient,
                                QualityGateService qualityGate,
                                PromptTemplateRenderer promptRenderer,
                                ModelCallSupport modelCallSupport,
                                AgentMetrics metrics) {
        this(objectMapper, modelClient, qualityGate, promptRenderer, modelCallSupport, metrics,
                new JsonOutputParser(objectMapper));
    }

    BaselinePipelineNode(ObjectMapper objectMapper,
                         ChatModelClient modelClient,
                         QualityGateService qualityGate,
                         PromptTemplateRenderer promptRenderer,
                         ModelCallSupport modelCallSupport,
                         AgentMetrics metrics,
                         JsonOutputParser outputParser) {
        this.modelClient = modelClient;
        this.qualityGate = qualityGate;
        this.promptRenderer = promptRenderer;
        this.modelCallSupport = modelCallSupport;
        this.metrics = metrics;
        this.outputParser = outputParser;
    }

    /**
     * 执行 A 或 B 组。底层 HTTP 的有限重试仍由 ModelCallSupport 负责，但不会触发业务修复。
     */
    public BaselinePipelineResult execute(String rawRequirement, EvaluationPipelineMode mode) {
        long start = System.nanoTime();
        State state = new State();
        BaselinePipelineResult result;
        if (rawRequirement == null || rawRequirement.isBlank()) {
            result = state.failure(mode == null ? "UNKNOWN" : mode.groupCode(), NodeStatus.FAILED,
                    false, "rawRequirement must not be blank", start);
        } else if (mode == null) {
            result = state.failure("UNKNOWN", NodeStatus.FAILED, false,
                    "evaluation mode must not be null", start);
        } else {
            result = run(rawRequirement, mode, state, start);
        }
        metrics.recordNodeCall(mode == null ? "evaluation_baseline" : mode.metricPrefix() + "_pipeline",
                result.status().name().toLowerCase(), result.elapsedMs());
        return result;
    }

    private BaselinePipelineResult run(String rawRequirement, EvaluationPipelineMode mode,
                                       State state, long start) {
        try {
            state.requirementJson = callExtractor(rawRequirement, mode, state);
            state.srsText = callWriter("writer-srs.st", "srsText", rawRequirement,
                    state.requirementJson, mode, state);
            state.usecaseCode = callWriter("writer-usecase.st", "usecaseCode", rawRequirement,
                    state.requirementJson, mode, state);
            state.flowchartCode = callWriter("writer-flowchart.st", "flowchartCode", rawRequirement,
                    state.requirementJson, mode, state);

            if (mode.gateEnabled()) {
                // B 组只记录门禁结果，不把 issues 再送回模型，也不增加任何修复调用。
                state.requirementGateResult = qualityGate.validateRequirements(rawRequirement,
                        state.requirementJson);
                state.diagramGateResult = qualityGate.validateDiagrams(state.usecaseCode,
                        state.flowchartCode);
            }
            return state.success(mode, start);
        } catch (ModelClientException ex) {
            return state.failure(mode.groupCode(), NodeStatus.DEGRADED, false,
                    ex.getMessage(), start);
        } catch (IllegalArgumentException ex) {
            state.parseFailed = true;
            return state.failure(mode.groupCode(), NodeStatus.FAILED, true,
                    "PARSE_FAILED: " + ex.getMessage(), start);
        } catch (RuntimeException ex) {
            return state.failure(mode.groupCode(), NodeStatus.FAILED, state.parseFailed,
                    ex.getMessage(), start);
        }
    }

    private JsonNode callExtractor(String rawRequirement, EvaluationPipelineMode mode, State state) {
        String prompt = promptRenderer.render("extractor-system.st",
                Map.of("rawRequirement", rawRequirement));
        ModelCompletion completion = complete(mode.metricPrefix() + "_extractor", prompt,
                "请只输出符合约定的 JSON 对象，不要输出 Markdown 代码围栏。", state);
        return outputParser.parseObject(completion.text());
    }

    private String callWriter(String templateName, String fieldName, String rawRequirement,
                              JsonNode requirementJson, EvaluationPipelineMode mode, State state) {
        String prompt = promptRenderer.render(templateName,
                Map.of("requirementJson", requirementJson.toPrettyString()));
        ModelCompletion completion = complete(mode.metricPrefix() + "_writer", prompt,
                "只输出包含字段 " + fieldName + " 的 JSON 对象。", state);
        JsonNode object = outputParser.parseObject(completion.text());
        return outputParser.requiredText(object, fieldName);
    }

    private ModelCompletion complete(String nodeName, String systemPrompt, String userPrompt,
                                     State state) {
        state.modelCallCount++;
        ModelCompletion completion = modelCallSupport.complete(modelClient, nodeName,
                List.of(new ModelMessage("system", systemPrompt),
                        new ModelMessage("user", userPrompt)), true);
        state.usage = add(state.usage, completion.usage());
        metrics.recordTokenUsage(nodeName, completion.usage().promptTokens(),
                completion.usage().generationTokens());
        return completion;
    }

    private static ModelUsage add(ModelUsage left, ModelUsage right) {
        return new ModelUsage(left.promptTokens() + right.promptTokens(),
                left.generationTokens() + right.generationTokens());
    }

    private static long elapsedMs(long start) {
        return Math.max(0, (System.nanoTime() - start) / 1_000_000);
    }

    private static final class State {
        private JsonNode requirementJson;
        private String srsText;
        private String usecaseCode;
        private String flowchartCode;
        private GateResult requirementGateResult;
        private GateResult diagramGateResult;
        private ModelUsage usage = ModelUsage.empty();
        private int modelCallCount;
        private boolean parseFailed;

        private BaselinePipelineResult success(EvaluationPipelineMode mode, long start) {
            return new BaselinePipelineResult(mode.groupCode(), NodeStatus.SUCCESS, requirementJson,
                    srsText, usecaseCode, flowchartCode, requirementGateResult, diagramGateResult,
                    usage, modelCallCount, false, elapsedMs(start), "");
        }

        private BaselinePipelineResult failure(String groupCode, NodeStatus status, boolean parseFailed,
                                               String message, long start) {
            return new BaselinePipelineResult(groupCode, status, requirementJson, srsText,
                    usecaseCode, flowchartCode, requirementGateResult, diagramGateResult,
                    usage, modelCallCount, parseFailed, elapsedMs(start), message);
        }
    }
}
