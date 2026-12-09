package com.reqforge.ai.api;

import com.reqforge.ai.evaluation.BaselinePipelineNode;
import com.reqforge.ai.evaluation.BaselinePipelineResult;
import com.reqforge.ai.evaluation.EvaluationPipelineMode;
import com.reqforge.ai.evaluation.ReadOnlyEvaluationValidationResult;
import com.reqforge.ai.evaluation.ReadOnlyEvaluationValidator;
import com.reqforge.common.api.Result;
import jakarta.validation.Valid;
import org.slf4j.MDC;
import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * A/B 组评测入口，仅在显式启用 evaluation profile 时注册。
 *
 * <p>解决问题：让评测脚本用相同的 HTTP 协议触发两组基线。不这么做会怎样：A/B 只能
 * 在测试类里运行，难以记录真实模型的耗时和 Token。如何验证：分别调用 /a、/b，A 的
 * gate 字段为 N/A，B 的 gate 字段有结果且两者都不会发生修复调用。大白话：这是两条
 * 只答一次题的流水线按钮，B 按钮答完后多做一次质检。</p>
 *
 * <p>学习映射：课程第 31 章分层接口；笔记外知识：通过固定路径表达实验组，避免把组别
 * 当成任意用户输入进入指标标签；第 8 章配置隔离对应实验接口按需启用，避免混入日常业务入口。</p>
 */
@RestController
@Profile("evaluation")
@RequestMapping(path = "/api/v1/evaluation", produces = MediaType.APPLICATION_JSON_VALUE)
public class BaselinePipelineController {

    private final BaselinePipelineNode baselineNode;
    private final ReadOnlyEvaluationValidator evaluationValidator;

    public BaselinePipelineController(BaselinePipelineNode baselineNode,
                                      ReadOnlyEvaluationValidator evaluationValidator) {
        this.baselineNode = baselineNode;
        this.evaluationValidator = evaluationValidator;
    }

    /** A 组：Extractor -> Writer，不运行门禁、Reviewer 或修复。 */
    @PostMapping(path = "/a", consumes = MediaType.APPLICATION_JSON_VALUE)
    public Result<BaselinePipelineResult> runA(@Valid @RequestBody BaselinePipelineRequest request) {
        return Result.success(baselineNode.execute(request.rawRequirement(),
                EvaluationPipelineMode.A_NO_GATE), MDC.get("traceId"));
    }

    /** B 组：Extractor -> Writer -> 门禁，只报告问题，不修复。 */
    @PostMapping(path = "/b", consumes = MediaType.APPLICATION_JSON_VALUE)
    public Result<BaselinePipelineResult> runB(@Valid @RequestBody BaselinePipelineRequest request) {
        return Result.success(baselineNode.execute(request.rawRequirement(),
                EvaluationPipelineMode.B_GATE_REPORT_ONLY), MDC.get("traceId"));
    }

    /**
     * 对任意一组已经生成的产物执行统一只读检查；结果不会回传给模型。
     */
    @PostMapping(path = "/validate", consumes = MediaType.APPLICATION_JSON_VALUE)
    public Result<ReadOnlyEvaluationValidationResult> validate(
            @Valid @RequestBody EvaluationArtifactRequest request) {
        return Result.success(evaluationValidator.validate(request.rawRequirement(),
                request.requirementJson(), request.srsText(), request.usecaseCode(),
                request.flowchartCode()), MDC.get("traceId"));
    }
}
