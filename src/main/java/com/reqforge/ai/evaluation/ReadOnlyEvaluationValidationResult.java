package com.reqforge.ai.evaluation;

import com.reqforge.service.gate.GateResult;

/**
 * 对四组生成物执行的只读评测结果。
 *
 * <p>解决问题：A、D 组不能在生成时接收门禁反馈，但评测仍必须对四组统一检查 Schema、
 * 引用和图语法。不这么做会怎样：A、D 组的结构质量没有同一把尺子，或者为了检查质量
 * 误把门禁结果反馈回生成过程。如何验证：生成接口返回后再调用 /validate，检查这里只读
 * 返回 GateResult，不会产生第二次模型调用。大白话：答卷交上来以后统一阅卷，阅卷结果
 * 不回头改分组的答题过程。</p>
 *
 * <p>学习映射：课程第 22 章结构质量指标；笔记外知识：离线评测与在线生成链路的隔离。</p>
 */
public record ReadOnlyEvaluationValidationResult(
        boolean artifactShapeComplete,
        GateResult requirementGateResult,
        GateResult diagramGateResult,
        boolean passed) {

    public ReadOnlyEvaluationValidationResult {
        if (requirementGateResult == null || diagramGateResult == null) {
            throw new IllegalArgumentException("evaluation gate results must not be null");
        }
    }
}
