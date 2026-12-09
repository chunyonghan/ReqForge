package com.reqforge.ai.model;

/**
 * 模型响应中的 Token 用量。
 *
 * <p>解决问题：把计费和评测需要的数字从模型正文中抽出来。
 * 不这么做会怎样：Token 成本无法和节点耗时、修复轮次关联，论文实验只能凭估算。
 * 如何验证：使用固定响应调用节点后，检查 AgentMetrics 的 prompt/generation Counter。
 * 大白话：这是模型本次回答的“字数账单”。</p>
 */
public record ModelUsage(long promptTokens, long generationTokens) {
    public ModelUsage {
        if (promptTokens < 0 || generationTokens < 0) {
            throw new IllegalArgumentException("token counts must not be negative");
        }
    }

    public static ModelUsage empty() {
        return new ModelUsage(0, 0);
    }
}
