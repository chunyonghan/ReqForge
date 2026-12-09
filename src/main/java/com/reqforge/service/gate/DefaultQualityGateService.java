package com.reqforge.service.gate;

import com.fasterxml.jackson.databind.JsonNode;
import com.reqforge.common.metrics.AgentMetrics;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

/**
 * 门禁总编排，结构错误先于昂贵的图检查返回。
 * 学习映射：第 24 章参数校验、第 25 章 Micrometer、第 26 章统一错误。
 * 解决问题：让修复节点拿到稳定规则 ID 和具体路径；否则只能靠模型猜测错误位置。
 * 验证方式：夹具逐项断言规则/路径，检查结构失败时绝不调用图检查器。
 * 大白话：先核对表格填得对不对，再把图送给检查工具。
 */
@Service
public class DefaultQualityGateService implements QualityGateService {
    private static final Logger log = LoggerFactory.getLogger(DefaultQualityGateService.class);
    private final JsonSchemaRequirementValidator schema;
    private final RequirementRules rules = new RequirementRules();
    private final PlantUmlSyntaxChecker plantUml;
    private final MermaidPrechecker mermaid;
    private final AgentMetrics metrics;

    /**
     * Spring 生产构造器：把门禁依赖集中在一个入口，应用启动后即可被流程编排服务注入。
     *
     * <p>问题：如果门禁只存在于测试代码，后续 Extractor/Writer 可能绕过同一套规则。
     * 不这么做会怎样：生产环境和单元测试各自 new 一套检查器，配置、Schema 版本和超时可能漂移。
     * 如何验证：启动 Spring 容器后检查 DefaultQualityGateService Bean 已创建，并调用 /actuator/health。
     * 大白话：这就是把“同一把质检尺”交给整个应用使用。</p>
     *
     * <p>学习映射：课程第 24 章参数校验、第 25 章依赖注入；笔记外知识：用独立 JVM 执行 PlantUML。</p>
     */
    @Autowired
    public DefaultQualityGateService(
            @Value("${reqforge.gate.schema-path:classpath:contract/requirement-schema.json}") String schemaPath,
            @Value("${reqforge.gate.plantuml-jar-path:classpath:tools/plantuml.jar}") String plantUmlJarPath,
            @Value("${reqforge.gate.plantuml-timeout-ms:5000}") long plantUmlTimeoutMs,
            @Value("${reqforge.gate.max-diagram-chars:100000}") int maxDiagramChars,
            @Value("${reqforge.gate.plantuml-max-output-bytes:16384}") int plantUmlMaxOutputBytes,
            AgentMetrics metrics) {
        this(new JsonSchemaRequirementValidator(schemaPath),
                new PlantUmlProcessChecker(plantUmlJarPath, plantUmlTimeoutMs,
                        maxDiagramChars, plantUmlMaxOutputBytes),
                new MermaidPrechecker(), metrics);
    }

    public DefaultQualityGateService(JsonSchemaRequirementValidator schema, PlantUmlSyntaxChecker plantUml,
                                     MermaidPrechecker mermaid, AgentMetrics metrics) {
        this.schema = Objects.requireNonNull(schema);
        this.plantUml = Objects.requireNonNull(plantUml);
        this.mermaid = Objects.requireNonNull(mermaid);
        this.metrics = Objects.requireNonNull(metrics);
    }

    @Override
    public GateResult validate(GateInput input) {
        long start = System.nanoTime();
        if (input == null) {
            return finish(new ArrayList<>(List.of(new GateIssue("SCHEMA_INVALID", GateIssue.Severity.ERROR,
                    "$.requirementJson", "门禁输入为空。", "完整 GateInput", null, "请传入门禁输入。"))), start);
        }
        List<GateIssue> issues = requirementIssues(input.rawRequirement(), input.requirementJson());
        // 保留契约顺序：JSON 出错就交回 Extractor，不用缺失的图制造无关错误。
        if (issues.isEmpty()) {
            checkDiagrams(input.usecaseCode(), input.flowchartCode(), issues);
        }
        return finish(issues, start);
    }

    @Override
    public GateResult validateRequirements(String rawRequirement, JsonNode requirementJson) {
        long start = System.nanoTime();
        return finish(requirementIssues(rawRequirement, requirementJson), start);
    }

    @Override
    public GateResult validateDiagrams(String usecaseCode, String flowchartCode) {
        long start = System.nanoTime();
        List<GateIssue> issues = new ArrayList<>();
        checkDiagrams(usecaseCode, flowchartCode, issues);
        return finish(issues, start);
    }

    private List<GateIssue> requirementIssues(String raw, JsonNode json) {
        List<GateIssue> issues = new ArrayList<>(schema.validate(json));
        issues.addAll(rules.validate(raw, json));
        return issues;
    }

    private void checkDiagrams(String usecase, String flowchart, List<GateIssue> issues) {
        // 一个工具失败也不跳过另一个；两张图都有机会收到各自的修复反馈。
        try {
            plantUml.check(usecase).ifPresent(issues::add);
        } catch (RuntimeException ex) {
            issues.add(toolFailure("PLANTUML_SYNTAX_INVALID", "$.usecaseCode", ex));
        }
        try {
            mermaid.check(flowchart).ifPresent(issues::add);
        } catch (RuntimeException ex) {
            issues.add(toolFailure("MERMAID_PRECHECK_INVALID", "$.flowchartCode", ex));
        }
    }

    private GateIssue toolFailure(String rule, String path, RuntimeException ex) {
        log.error("gate tool failed: traceId={}, nodeName=quality_gate, exceptionType={}",
                MDC.get("traceId"), ex.getClass().getName());
        return new GateIssue(rule, GateIssue.Severity.ERROR, path,
                "检查器异常，不能认定为通过。", "检查器正常完成", ex.getClass().getSimpleName(),
                "排查工具环境后重试；不要把工具故障当作需求语义问题。");
    }

    private GateResult finish(List<GateIssue> issues, long start) {
        // 稳定排序方便复现、测试和修复轮次比较；不依赖第三方集合的遍历顺序。
        issues.sort(Comparator.comparing(GateIssue::ruleId).thenComparing(GateIssue::path)
                .thenComparing(GateIssue::message));
        GateResult result = new GateResult(issues);
        long durationMs = (System.nanoTime() - start) / 1_000_000;
        metrics.recordNodeCall("quality_gate", result.passed() ? "success" : "failure", durationMs);
        // 每次检查每种规则至多计一次；路径和用户 ID 不进入指标标签。
        issues.stream().map(GateIssue::ruleId).distinct().forEach(metrics::recordGateFailure);
        log.info("gate finished: traceId={}, nodeName=quality_gate, durationMs={}, passed={}, issueCount={}",
                MDC.get("traceId"), durationMs, result.passed(), issues.size());
        return result;
    }
}
