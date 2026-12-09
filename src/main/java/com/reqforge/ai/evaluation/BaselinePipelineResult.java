package com.reqforge.ai.evaluation;

import com.fasterxml.jackson.databind.JsonNode;
import com.reqforge.ai.model.ModelUsage;
import com.reqforge.ai.model.NodeStatus;
import com.reqforge.service.gate.GateResult;

/**
 * A/B 组一次性 Extractor -> Writer 流水线的统一结果。
 *
 * <p>解决问题：A、B 组必须用同一输出形状交给评测脚本，B 组的门禁结果也要和生成结果
 * 分开记录。不这么做会怎样：门禁失败会被误当成模型无法生成，或者 A 组缺少门禁字段
 * 导致结果无法比较。如何验证：A 组两个门禁字段为空，B 组两个字段都有值且不触发修复；
 * 所有解析失败样本都保留 {@code parseFailed=true}。大白话：这是给 A/B 两组统一的
 * 成绩单，B 组多一栏质检报告，但不会让模型重做。</p>
 *
 * <p>学习映射：课程第 22 章评测数据结构和第 30 章验收契约；笔记外知识：把生成状态、
 * 门禁状态和解析状态拆开，避免单一 SUCCESS 字段掩盖流程事实。</p>
 */
public record BaselinePipelineResult(
        String group,
        NodeStatus status,
        JsonNode requirementJson,
        String srsText,
        String usecaseCode,
        String flowchartCode,
        GateResult requirementGateResult,
        GateResult diagramGateResult,
        ModelUsage usage,
        int modelCallCount,
        boolean parseFailed,
        long elapsedMs,
        String failureMessage) {

    public BaselinePipelineResult {
        if (group == null || group.isBlank() || status == null || usage == null
                || modelCallCount < 0 || elapsedMs < 0) {
            throw new IllegalArgumentException("baseline pipeline result is invalid");
        }
        failureMessage = failureMessage == null ? "" : failureMessage;
    }

    /** 四类产物都解析成功；A/B 的门禁是否通过由 {@link #gatesPassed()} 单独判断。 */
    public boolean parsedSuccessfully() {
        return status == NodeStatus.SUCCESS
                && !parseFailed
                && requirementJson != null
                && srsText != null
                && usecaseCode != null
                && flowchartCode != null;
    }

    /** Jackson/HTTP 客户端可识别的布尔 getter。 */
    public boolean isParsedSuccessfully() {
        return parsedSuccessfully();
    }

    /** B 组已经执行过两类门禁；A 组故意返回 false 表示 N/A。 */
    public boolean gatesChecked() {
        return requirementGateResult != null && diagramGateResult != null;
    }

    /** Jackson/HTTP 客户端可识别的布尔 getter。 */
    public boolean isGatesChecked() {
        return gatesChecked();
    }

    /** 只有 B 组的两类门禁均通过时返回 true。 */
    public boolean gatesPassed() {
        return gatesChecked() && requirementGateResult.passed() && diagramGateResult.passed();
    }

    /** Jackson/HTTP 客户端可识别的布尔 getter。 */
    public boolean isGatesPassed() {
        return gatesPassed();
    }
}
