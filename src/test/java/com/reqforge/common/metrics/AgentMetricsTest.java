package com.reqforge.common.metrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 使用 SimpleMeterRegistry 在内存中验证指标，不启动 Spring 容器、不访问 Prometheus。
 *
 * <p>学习映射：课程第 25 章 Micrometer/Prometheus，检查 Counter、Timer 和低基数标签。</p>
 */
class AgentMetricsTest {

    /** 独立的内存指标注册表，确保各测试之间没有共享指标状态。 */
    private SimpleMeterRegistry registry;
    /** 被测组件直接接收 MeterRegistry 接口，不依赖 Spring 注入流程。 */
    private AgentMetrics agentMetrics;

    /** 每个测试创建全新的 Registry，避免上一个场景的计数影响断言。 */
    @BeforeEach
    void setUp() {
        registry = new SimpleMeterRegistry();
        agentMetrics = new AgentMetrics(registry);
    }

    /** 关闭内存 Registry，释放测试资源。 */
    @AfterEach
    void tearDown() {
        registry.close();
    }

    /** 节点结束后应累计一次调用，并把耗时与固定标签写入 Timer。 */
    @Test
    void recordsNodeCallCountDurationAndTags() {
        // Given：模拟 Extractor 成功处理一次请求，耗时 125 毫秒。
        agentMetrics.recordNodeCall("extractor", "success", 125);

        // Then：Counter 按 node/status 计数，Timer 保存同一标签组合下的耗时。
        Counter calls = registry.get("reqforge.agent.node.calls")
                .tag("node", "extractor")
                .tag("status", "success")
                .counter();
        Timer duration = registry.get("reqforge.agent.node.duration")
                .tag("node", "extractor")
                .tag("status", "success")
                .timer();

        assertEquals(1.0, calls.count());
        assertEquals(1L, duration.count());
        assertEquals(125.0, duration.totalTime(TimeUnit.MILLISECONDS), 0.001);
    }

    /** 模型响应 Usage 到达后应分别累计输入与生成 Token，不把正文放进指标。 */
    @Test
    void recordsPromptAndGenerationTokenCountsWithTags() {
        // Given：模拟 Writer 一次模型调用消耗 80 个输入 Token、生成 30 个 Token。
        agentMetrics.recordTokenUsage("writer", 80, 30);

        // Then：两类 Token 使用同一指标名，通过固定 type 标签分别核算。
        Counter promptTokens = registry.get("reqforge.agent.tokens")
                .tag("node", "writer")
                .tag("type", "prompt")
                .counter();
        Counter generationTokens = registry.get("reqforge.agent.tokens")
                .tag("node", "writer")
                .tag("type", "generation")
                .counter();

        assertEquals(80.0, promptTokens.count());
        assertEquals(30.0, generationTokens.count());
        assertEquals("writer", promptTokens.getId().getTag("node"));
        assertEquals("prompt", promptTokens.getId().getTag("type"));
        assertEquals("generation", generationTokens.getId().getTag("type"));
    }

    /** 每个门禁规则失败都应累加到该规则对应的有限标签序列。 */
    @Test
    void recordsGateFailureCountAndRuleTag() {
        // Given：模拟一次 Schema 结构检查失败。
        agentMetrics.recordGateFailure("SCHEMA_INVALID");

        // Then：失败数和规则标签都可由监控系统查询。
        Counter failures = registry.get("reqforge.gate.failures")
                .tag("rule", "SCHEMA_INVALID")
                .counter();

        assertEquals(1.0, failures.count());
        assertEquals("SCHEMA_INVALID", failures.getId().getTag("rule"));
    }

    /** 无意义的空标签和负数输入必须被拒绝，避免生成误导指标。 */
    @Test
    void rejectsBlankTagsAndNegativeMeasurements() {
        // Then：标签值为空时拒绝写入；耗时和 Token 计数不能为负数。
        assertThrows(IllegalArgumentException.class,
                () -> agentMetrics.recordNodeCall(" ", "success", 10));
        assertThrows(IllegalArgumentException.class,
                () -> agentMetrics.recordNodeCall("writer", "success", -1));
        assertThrows(IllegalArgumentException.class,
                () -> agentMetrics.recordTokenUsage("writer", -1, 0));
        assertThrows(IllegalArgumentException.class,
                () -> agentMetrics.recordTokenUsage("writer", 0, -1));
        assertThrows(IllegalArgumentException.class,
                () -> agentMetrics.recordGateFailure(""));
    }
}
