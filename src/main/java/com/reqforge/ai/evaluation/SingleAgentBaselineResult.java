package com.reqforge.ai.evaluation;

import com.fasterxml.jackson.databind.JsonNode;
import com.reqforge.ai.model.ModelUsage;
import com.reqforge.ai.model.NodeStatus;

/**
 * D 组单 Agent 的一次性直出结果。
 *
 * <p>解决问题：评测脚本需要同时拿到结构化需求、SRS 和两张图，并区分模型调用失败
 * 与“响应无法解析成统一 JSON”的失败类型。不这么做会怎样：D 组的解析失败可能被
 * 静默丢弃，导致基线结果看起来虚高。如何验证：给节点一份合法响应和一份截断 JSON，
 * 分别断言 {@code parsedSuccessfully()} 和 {@code parseFailed()}。大白话：这是把
 * 单 Agent 一次回答的四样东西和失败原因一起装进一个结果信封。</p>
 *
 * <p>学习映射：课程第 22 章评测指标和第 30 章 SPEC/验收；笔记外知识：评测中显式保留
 * PARSE_FAILED 样本，避免只统计“成功回答”的幸存者偏差。</p>
 */
public record SingleAgentBaselineResult(
        NodeStatus status,
        JsonNode requirementJson,
        String srsText,
        String usecaseCode,
        String flowchartCode,
        ModelUsage usage,
        boolean parseFailed,
        long elapsedMs,
        String failureMessage) {

    public SingleAgentBaselineResult {
        if (status == null || usage == null || elapsedMs < 0) {
            throw new IllegalArgumentException("status, usage and elapsedMs are invalid");
        }
    }

    /**
     * 只有四个产物都存在且模型响应没有解析失败时才算可供统一评测的样本。
     * D 组不会在这里调用门禁；结构和图语法检查由评测脚本统一只读执行。
     */
    public boolean parsedSuccessfully() {
        return status == NodeStatus.SUCCESS
                && !parseFailed
                && requirementJson != null
                && srsText != null
                && usecaseCode != null
                && flowchartCode != null;
    }

    /** Jackson/HTTP 客户端可识别的布尔 getter；与领域方法保持同一语义。 */
    public boolean isParsedSuccessfully() {
        return parsedSuccessfully();
    }
}
