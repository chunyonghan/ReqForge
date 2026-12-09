package com.reqforge.ai.support;

import com.reqforge.ai.model.ChatModelClient;
import com.reqforge.ai.model.ModelClientException;
import com.reqforge.ai.model.ModelCompletion;
import com.reqforge.ai.model.ModelMessage;
import com.reqforge.ai.model.ModelToolDefinition;
import com.reqforge.ai.model.ToolCallingModelClient;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 模型调用的有限重试器。
 *
 * <p>解决问题：429、临时 5xx 或网络抖动不应立刻让整条需求流程失败。
 * 不这么做会怎样：一次瞬时故障就会丢失整次任务；反过来无限重试又会扩大费用和延迟。
 * 如何验证：fake client 第一次抛可重试异常、第二次返回结果，断言总调用次数为 2；连续失败时断言不超过上限。
 * 大白话：这是模型调用外面的“保险丝”，最多再试几次，绝不一直试。</p>
 *
 * <p>学习映射：课程第 8 章异常与降级；笔记外知识：指数退避和只对可重试故障重试。</p>
 */
@Component
public class ModelCallSupport {

    private final int maxRetries;
    private final long initialBackoffMs;

    public ModelCallSupport(
            @Value("${reqforge.ai.max-retries:2}") int maxRetries,
            @Value("${reqforge.ai.retry-backoff-ms:250}") long initialBackoffMs) {
        if (maxRetries < 0 || initialBackoffMs < 0) {
            throw new IllegalArgumentException("retry settings must not be negative");
        }
        this.maxRetries = maxRetries;
        this.initialBackoffMs = initialBackoffMs;
    }

    /**
     * 调用模型并按有限策略重试。
     */
    public ModelCompletion complete(ChatModelClient client, String nodeName,
                                    List<ModelMessage> messages, boolean jsonMode) {
        ModelClientException last = null;
        for (int attempt = 0; attempt <= maxRetries; attempt++) {
            try {
                return client.complete(nodeName, messages, jsonMode);
            } catch (ModelClientException ex) {
                last = ex;
                if (!ex.retryable() || attempt == maxRetries) {
                    throw ex;
                }
                sleepBackoff(attempt);
            }
        }
        throw last == null
                ? new ModelClientException("模型调用未返回结果。", false, 0)
                : last;
    }

    /**
     * 对带工具定义的调用复用普通模型调用的有限重试策略。
     * 工具调用也可能遇到限流或网关抖动，但重试次数仍受配置约束，避免 Reviewer 产生无界成本。
     */
    public ModelCompletion completeWithTools(ToolCallingModelClient client, String nodeName,
                                             List<ModelMessage> messages, boolean jsonMode,
                                             List<ModelToolDefinition> tools) {
        if (client == null) {
            throw new IllegalArgumentException("tool calling client must not be null");
        }
        ModelClientException last = null;
        for (int attempt = 0; attempt <= maxRetries; attempt++) {
            try {
                return client.completeWithTools(nodeName, messages, jsonMode, tools);
            } catch (ModelClientException ex) {
                last = ex;
                if (!ex.retryable() || attempt == maxRetries) {
                    throw ex;
                }
                sleepBackoff(attempt);
            }
        }
        throw last == null
                ? new ModelClientException("模型工具调用未返回结果。", false, 0)
                : last;
    }

    int maxRetries() {
        return maxRetries;
    }

    private void sleepBackoff(int attempt) {
        long delay = initialBackoffMs * (1L << Math.min(attempt, 10));
        if (delay == 0) {
            return;
        }
        try {
            Thread.sleep(delay);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ModelClientException("模型重试被中断。", ex, false, 0);
        }
    }
}
