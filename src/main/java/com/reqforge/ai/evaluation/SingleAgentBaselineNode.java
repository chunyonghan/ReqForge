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
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

/**
 * D 组单 Agent 基线：一次模型调用同时生成四类产物。
 *
 * <p>解决问题：给 C 组完整工作流提供可复现的“单次直出”对照组。不这么做会怎样：
 * 只能拿工作流结果和人工样例比较，无法观察多阶段拆分、门禁、Reviewer 与修复
 * 组合带来的质量和成本变化。如何验证：fake client 返回一个四字段 JSON 时只调用一次
 * 模型；返回坏 JSON 时直接记录 PARSE_FAILED，不触发门禁、Reviewer 或修复。大白话：
 * 这是让一个 Agent 一口气交卷，程序只负责收卷和记分，不帮它改答案。</p>
 *
 * <p>学习映射：课程第 28/29 章工作流编排、第 22 章评测意识；笔记外知识：
 * 单次生成基线必须保持“生成过程不受评测反馈影响”，否则对照组会被污染。</p>
 */
@Service
// 学习映射：第 8 章配置隔离。基线保留用于回归，但不作为日常应用的第四个 Agent。
@Profile("evaluation")
public class SingleAgentBaselineNode {

    /** 固定节点名用于低基数指标和评测汇总，不能改成用户输入。 */
    static final String NODE_NAME = "d_single_agent";

    private final ChatModelClient modelClient;
    private final PromptTemplateRenderer promptRenderer;
    private final ModelCallSupport modelCallSupport;
    private final AgentMetrics metrics;
    private final JsonOutputParser outputParser;

    @Autowired
    public SingleAgentBaselineNode(ObjectMapper objectMapper,
                                   ChatModelClient modelClient,
                                   PromptTemplateRenderer promptRenderer,
                                   ModelCallSupport modelCallSupport,
                                   AgentMetrics metrics) {
        this(objectMapper, modelClient, promptRenderer, modelCallSupport, metrics,
                new JsonOutputParser(objectMapper));
    }

    SingleAgentBaselineNode(ObjectMapper objectMapper,
                            ChatModelClient modelClient,
                            PromptTemplateRenderer promptRenderer,
                            ModelCallSupport modelCallSupport,
                            AgentMetrics metrics,
                            JsonOutputParser outputParser) {
        this.modelClient = modelClient;
        this.promptRenderer = promptRenderer;
        this.modelCallSupport = modelCallSupport;
        this.metrics = metrics;
        this.outputParser = outputParser;
    }

    /**
     * 执行一次 D 组生成。除底层 HTTP 的有限重试外，不允许业务层二次生成或修复。
     */
    public SingleAgentBaselineResult execute(String rawRequirement) {
        long start = System.nanoTime();
        SingleAgentBaselineResult result;
        if (rawRequirement == null || rawRequirement.isBlank()) {
            result = failure(NodeStatus.FAILED, false, ModelUsage.empty(),
                    "rawRequirement must not be blank", start);
        } else {
            result = callOnce(rawRequirement, start);
        }
        metrics.recordNodeCall(NODE_NAME, result.status().name().toLowerCase(), result.elapsedMs());
        return result;
    }

    private SingleAgentBaselineResult callOnce(String rawRequirement, long start) {
        ModelUsage usage = ModelUsage.empty();
        try {
            String prompt = promptRenderer.render("d-group-single-agent.st",
                    Map.of("rawRequirement", rawRequirement));
            ModelCompletion completion = modelCallSupport.complete(
                    modelClient,
                    NODE_NAME,
                    List.of(
                            new ModelMessage("system", prompt),
                            new ModelMessage("user", "只输出一个包含 requirementJson、srsText、usecaseCode、flowchartCode 的 JSON 对象。")
                    ),
                    true);
            usage = completion.usage();
            metrics.recordTokenUsage(NODE_NAME, usage.promptTokens(), usage.generationTokens());

            JsonNode root = outputParser.parseObject(completion.text());
            JsonNode requirementJson = root.get("requirementJson");
            if (requirementJson == null || !requirementJson.isObject()) {
                throw new IllegalArgumentException("model JSON field must be an object: requirementJson");
            }
            String srsText = outputParser.requiredText(root, "srsText");
            String usecaseCode = outputParser.requiredText(root, "usecaseCode");
            String flowchartCode = outputParser.requiredText(root, "flowchartCode");

            // 这里故意不调用 QualityGateService：D 组必须把原始直出质量交给统一评测器检查。
            return new SingleAgentBaselineResult(NodeStatus.SUCCESS, requirementJson, srsText,
                    usecaseCode, flowchartCode, usage, false, elapsedMs(start), null);
        } catch (IllegalArgumentException ex) {
            return failure(NodeStatus.FAILED, true, usage,
                    "PARSE_FAILED: " + ex.getMessage(), start);
        } catch (ModelClientException ex) {
            return failure(NodeStatus.DEGRADED, false, usage, ex.getMessage(), start);
        } catch (RuntimeException ex) {
            return failure(NodeStatus.FAILED, true, usage,
                    "PARSE_FAILED: " + ex.getMessage(), start);
        }
    }

    private SingleAgentBaselineResult failure(NodeStatus status, boolean parseFailed,
                                              ModelUsage usage, String message, long start) {
        return new SingleAgentBaselineResult(status, null, null, null, null, usage,
                parseFailed, elapsedMs(start), message);
    }

    private static long elapsedMs(long start) {
        return Math.max(0, (System.nanoTime() - start) / 1_000_000);
    }
}
