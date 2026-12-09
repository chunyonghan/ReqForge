package com.reqforge.ai.model;

import java.util.List;

/**
 * 模型调用的最小领域结果。
 *
 * <p>只保留节点真正需要的正文和用量，避免把原始响应、密钥或完整 Prompt 带进业务状态。
 * 原始 HTTP 响应不写日志、不落库，减少敏感信息泄漏面。</p>
 */
public record ModelCompletion(String text, ModelUsage usage, List<ModelToolCall> toolCalls) {

    /** 保留普通模型调用的旧构造函数，避免已有节点和测试被 Tool Calling 细节污染。 */
    public ModelCompletion(String text, ModelUsage usage) {
        this(text, usage, List.of());
    }

    public ModelCompletion {
        if ((text == null || text.isBlank()) && (toolCalls == null || toolCalls.isEmpty())) {
            throw new IllegalArgumentException("model completion text must not be blank");
        }
        text = text == null ? "" : text;
        usage = usage == null ? ModelUsage.empty() : usage;
        toolCalls = List.copyOf(toolCalls == null ? List.of() : toolCalls);
    }
}
