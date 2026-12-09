package com.reqforge.common.metrics;

import io.micrometer.core.instrument.MeterRegistry;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import org.springframework.stereotype.Component;

/**
 * 统一记录 ReqForge 工作流的低基数运行指标。
 *
 * <p>学习映射：课程第 25 章 Micrometer/Prometheus，涉及 MeterRegistry、Counter 和 Timer。
 * Actuator 与 Prometheus Registry 负责把这里记录的指标通过管理端点暴露给采集端。</p>
 *
 * <p>标签只能传代码中固定、数量有限的节点名、状态和门禁规则名；禁止传入用户输入、
 * traceId、taskId 等每次请求都可能不同的值，避免产生大量时间序列。</p>
 */
@Component
public class AgentMetrics {

    /** 节点调用次数；按固定节点名和执行状态区分。 */
    static final String NODE_CALLS_METRIC = "reqforge.agent.node.calls";
    /** 节点执行耗时；Timer 会记录次数、总耗时，并可供后端计算分布。 */
    static final String NODE_DURATION_METRIC = "reqforge.agent.node.duration";
    /** Token 数量；通过 type 标签区分 prompt 与 generation。 */
    static final String TOKEN_USAGE_METRIC = "reqforge.agent.tokens";
    /** 确定性门禁规则失败次数；按固定规则名区分。 */
    static final String GATE_FAILURE_METRIC = "reqforge.gate.failures";

    /** Micrometer 门面接口；运行时可连接 Prometheus 或测试用的内存 Registry。 */
    private final MeterRegistry meterRegistry;

    /**
     * 注入 Micrometer 的顶层指标接口，避免业务组件依赖具体的 Prometheus 实现。
     *
     * @param meterRegistry Spring 根据当前配置提供的指标注册表
     */
    public AgentMetrics(MeterRegistry meterRegistry) {
        this.meterRegistry = Objects.requireNonNull(meterRegistry, "meterRegistry must not be null");
    }

    /**
     * 记录一个工作流节点的执行次数和耗时。
     *
     * <p>业务调用场景：Extractor、Writer、Reviewer 或门禁节点结束后，由调用方计算本次
     * 执行时长并调用此方法；成功、失败或降级结果均应记录一次，便于统计成功率与延迟。</p>
     *
     * @param nodeName 固定的节点名称，例如 extractor 或 writer
     * @param status 固定的执行结果，例如 success、failure 或 degraded
     * @param durationMs 本次节点执行耗时，单位为毫秒，不能为负数
     */
    public void recordNodeCall(String nodeName, String status, long durationMs) {
        String validatedNodeName = requireTagValue(nodeName, "nodeName");
        String validatedStatus = requireTagValue(status, "status");
        if (durationMs < 0) {
            throw new IllegalArgumentException("durationMs must not be negative");
        }

        // Counter回答“调用了多少次”；node/status 必须来自有限集合，而不是请求数据。
        meterRegistry.counter(
                NODE_CALLS_METRIC,
                "node", validatedNodeName,
                "status", validatedStatus
        ).increment();

        // Timer回答“调用花了多久”；统一按毫秒传入，由 Micrometer 转成后端所需单位。
        meterRegistry.timer(
                NODE_DURATION_METRIC,
                "node", validatedNodeName,
                "status", validatedStatus
        ).record(durationMs, TimeUnit.MILLISECONDS);
    }

    /**
     * 记录模型调用的输入与输出 Token 数量。
     *
     * <p>业务调用场景：收到模型响应及其 Usage 元数据后，调用方分别传入 Prompt Token
     * 和生成 Token 数；Token 数是成本估算依据，只记录数量，不保存 Prompt 或响应正文。</p>
     *
     * @param nodeName 发起模型调用的固定节点名称
     * @param promptTokens 本次请求消耗的输入 Token 数，不能为负数
     * @param genTokens 本次响应消耗的输出 Token 数，不能为负数
     */
    public void recordTokenUsage(String nodeName, long promptTokens, long genTokens) {
        String validatedNodeName = requireTagValue(nodeName, "nodeName");
        if (promptTokens < 0 || genTokens < 0) {
            throw new IllegalArgumentException("Token counts must not be negative");
        }

        // Counter适合累计Token这种非负用量；type 标签区分输入和生成，便于分别核算成本。
        meterRegistry.counter(
                TOKEN_USAGE_METRIC,
                "node", validatedNodeName,
                "type", "prompt"
        ).increment(promptTokens);
        meterRegistry.counter(
                TOKEN_USAGE_METRIC,
                "node", validatedNodeName,
                "type", "generation"
        ).increment(genTokens);
    }

    /**
     * 记录一次确定性门禁规则失败。
     *
     * <p>业务调用场景：QualityGateService 发现 JSON、引用或图语法问题时，对每个失败规则
     * 调用一次；该计数可帮助识别最常触发的规则，但不记录具体需求内容或 traceId。</p>
     *
     * @param ruleName 固定的门禁规则名，例如 SCHEMA_INVALID
     */
    public void recordGateFailure(String ruleName) {
        String validatedRuleName = requireTagValue(ruleName, "ruleName");
        meterRegistry.counter(
                GATE_FAILURE_METRIC,
                "rule", validatedRuleName
        ).increment();
    }

    /**
     * 记录一次白名单工具调用。工具名来自代码注册表，不接受用户输入，避免指标高基数。
     * 课程映射：第 25 章 Micrometer Counter；笔记外知识：Agent Tool 调用的可观测性。
     */
    public void recordToolCall(String toolName, String status) {
        String validatedToolName = requireTagValue(toolName, "toolName");
        String validatedStatus = requireTagValue(status, "status");
        meterRegistry.counter(
                "reqforge.agent.tool.calls",
                "tool", validatedToolName,
                "status", validatedStatus
        ).increment();
    }

    /**
     * 校验并规范标签值，阻止空标签造成指标难以区分。
     *
     * <p>此校验不能替代低基数约束；调用方仍须使用预定义的名称集合，不能把动态业务数据
     * 作为标签值。</p>
     *
     * @param value 待用作指标标签的值
     * @param parameterName 参数名，用于构造易读异常
     * @return 去除首尾空白后的标签值
     */
    private String requireTagValue(String value, String parameterName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(parameterName + " must not be blank");
        }
        return value.trim();
    }
}
