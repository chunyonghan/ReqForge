package com.reqforge.service.gate;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.reqforge.common.metrics.AgentMetrics;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

/**
 * QualityGateService 的规则级测试。
 *
 * <p>测试场景对应模块 2 的冻结夹具：合法结果、缺字段、重复 ID、悬空引用、
 * 原文引用、PlantUML 和 Mermaid。PlantUML 进程在这里使用可控替身，
 * 真实子进程的异常边界由 PlantUmlProcessCheckerTest 单独覆盖。</p>
 */
class QualityGateServiceTest {

    private static final String RAW_REQUIREMENT =
            "管理员可以提交需求。系统应在3秒内返回结果。超过3天需要审批。无法保存需求。";

    private final ObjectMapper objectMapper = new ObjectMapper();
    private QualityGateService gate;

    @BeforeEach
    void setUp() {
        JsonSchemaRequirementValidator schemaValidator =
                new JsonSchemaRequirementValidator("classpath:contract/requirement-schema.json");
        PlantUmlSyntaxChecker successfulPlantUml = source -> Optional.empty();
        gate = new DefaultQualityGateService(schemaValidator, successfulPlantUml,
                new MermaidPrechecker(), new AgentMetrics(new SimpleMeterRegistry()));
    }

    @Test
    void validFixturePassesAllDeterministicChecks() throws IOException {
        GateResult result = gate.validate(input("valid-requirement.json", "valid-usecase.puml", "valid-flow.mmd"));

        assertTrue(result.passed());
        assertTrue(result.issues().isEmpty());
    }

    @Test
    void aSecondValidResultWithEmptyOptionalRelationsStillPasses() throws IOException {
        ObjectNode json = fixture("valid-requirement.json");
        ((ObjectNode) json.withArray("actors").get(0)).withArray("relatedRequirementIds").removeAll();
        ((ObjectNode) json.withArray("businessRules").get(0)).withArray("relatedRequirementIds").removeAll();
        ((ObjectNode) json.withArray("exceptions").get(0)).withArray("relatedRequirementIds").removeAll();

        GateResult result = gate.validate(new GateInput(RAW_REQUIREMENT, json,
                fixtureText("valid-usecase.puml"), fixtureText("valid-flow.mmd")));

        assertTrue(result.passed());
        assertTrue(result.issues().isEmpty());
    }

    @Test
    void missingRequiredTopLevelFieldReturnsSchemaIssue() throws IOException {
        GateResult result = gate.validate(input("missing-field.json", "valid-usecase.puml", "valid-flow.mmd"));

        assertFalse(result.passed());
        assertHasRule(result.issues(), "SCHEMA_INVALID");
    }

    @Test
    void invalidEnumReturnsSchemaIssue() throws IOException {
        ObjectNode json = fixture("valid-requirement.json");
        ((ObjectNode) json.withArray("nonFunctionalRequirements").get(0)).put("qualityAttribute", "NOT_A_QUALITY");

        GateResult result = gate.validate(new GateInput(RAW_REQUIREMENT, json,
                fixtureText("valid-usecase.puml"), fixtureText("valid-flow.mmd")));

        assertFalse(result.passed());
        assertHasRule(result.issues(), "SCHEMA_INVALID");
    }

    @Test
    void duplicateRequirementIdsAreRejected() throws IOException {
        GateResult result = gate.validate(input("duplicate-id.json", "valid-usecase.puml", "valid-flow.mmd"));

        assertFalse(result.passed());
        assertHasRule(result.issues(), "REQUIREMENT_ID_DUPLICATE");
    }

    @Test
    void duplicateEntityIdsAreRejected() throws IOException {
        ObjectNode json = fixture("valid-requirement.json");
        ObjectNode duplicateActor = json.withArray("actors").addObject();
        duplicateActor.put("actorId", "ACT-001");
        duplicateActor.put("name", "另一个管理员");
        duplicateActor.put("description", "重复标识符测试对象");
        duplicateActor.put("sourceQuote", "管理员");
        duplicateActor.withArray("relatedRequirementIds").add("FR-001");

        GateResult result = gate.validate(new GateInput(RAW_REQUIREMENT, json,
                fixtureText("valid-usecase.puml"), fixtureText("valid-flow.mmd")));

        assertFalse(result.passed());
        assertHasRule(result.issues(), "ENTITY_ID_DUPLICATE");
    }

    @Test
    void danglingTraceabilityReferenceIsRejected() throws IOException {
        GateResult result = gate.validate(input("dangling-traceability.json", "valid-usecase.puml", "valid-flow.mmd"));

        assertFalse(result.passed());
        assertHasRule(result.issues(), "REQUIREMENT_REFERENCE_INVALID");
    }

    @Test
    void danglingRelatedRequirementReferenceIsRejected() throws IOException {
        ObjectNode json = fixture("valid-requirement.json");
        ((ObjectNode) json.withArray("actors").get(0)).withArray("relatedRequirementIds").set(0,
                objectMapper.getNodeFactory().textNode("FR-404"));

        GateResult result = gate.validate(new GateInput(RAW_REQUIREMENT, json,
                fixtureText("valid-usecase.puml"), fixtureText("valid-flow.mmd")));

        assertFalse(result.passed());
        assertHasRule(result.issues(), "REQUIREMENT_REFERENCE_INVALID");
    }

    @Test
    void blankRequiredValueIsRejectedButPendingMarkerIsAllowed() throws IOException {
        ObjectNode blankJson = fixture("valid-requirement.json");
        ((ObjectNode) blankJson.withArray("functionalRequirements").get(0)).put("title", "   ");
        GateResult blankResult = gate.validate(new GateInput(RAW_REQUIREMENT, blankJson,
                fixtureText("valid-usecase.puml"), fixtureText("valid-flow.mmd")));
        assertFalse(blankResult.passed());
        assertHasRule(blankResult.issues(), "REQUIRED_VALUE_BLANK");

        ObjectNode pendingJson = fixture("valid-requirement.json");
        ((ObjectNode) pendingJson.withArray("acceptanceCriteria").get(0)).put("verificationMethod", "待确认");
        ((ObjectNode) pendingJson.withArray("acceptanceCriteria").get(0)).put("expectedResult", "待确认");
        GateResult pendingResult = gate.validate(new GateInput(RAW_REQUIREMENT, pendingJson,
                fixtureText("valid-usecase.puml"), fixtureText("valid-flow.mmd")));
        assertTrue(pendingResult.passed());
    }

    @Test
    void sourceQuoteMustBeLiteralSubstringAndSourceTextIsRequired() throws IOException {
        ObjectNode invalidQuote = fixture("valid-requirement.json");
        ((ObjectNode) invalidQuote.withArray("functionalRequirements").get(0)).put("sourceQuote", "原文没有这句话");
        GateResult quoteResult = gate.validate(new GateInput(RAW_REQUIREMENT, invalidQuote,
                fixtureText("valid-usecase.puml"), fixtureText("valid-flow.mmd")));
        assertFalse(quoteResult.passed());
        assertHasRule(quoteResult.issues(), "SOURCE_QUOTE_NOT_FOUND");

        GateResult missingSourceResult = gate.validate(new GateInput(" ", fixture("valid-requirement.json"),
                fixtureText("valid-usecase.puml"), fixtureText("valid-flow.mmd")));
        assertFalse(missingSourceResult.passed());
        assertHasRule(missingSourceResult.issues(), "SOURCE_TEXT_MISSING");
    }

    @Test
    void invalidFlowchartStopsAtMermaidRule() throws IOException {
        GateResult result = gate.validate(input("valid-requirement.json", "valid-usecase.puml", "invalid-flow.mmd"));

        assertFalse(result.passed());
        assertHasRule(result.issues(), "MERMAID_PRECHECK_INVALID");
    }

    @Test
    void plantUmlFailureIsReturnedAsGateIssue() throws IOException {
        PlantUmlSyntaxChecker failedPlantUml = source -> Optional.of(new GateIssue(
                "PLANTUML_SYNTAX_INVALID", GateIssue.Severity.ERROR, "$.usecaseCode",
                "测试用 PlantUML 检查器返回语法错误。", "语法检查通过", "fixture error", "修复用例图。"));
        QualityGateService failedGate = new DefaultQualityGateService(
                new JsonSchemaRequirementValidator("classpath:contract/requirement-schema.json"),
                failedPlantUml,
                new MermaidPrechecker(), new AgentMetrics(new SimpleMeterRegistry()));

        GateResult result = failedGate.validate(input("valid-requirement.json", "invalid-usecase.puml", "valid-flow.mmd"));

        assertFalse(result.passed());
        assertHasRule(result.issues(), "PLANTUML_SYNTAX_INVALID");
    }

    private GateInput input(String jsonName, String plantUmlName, String mermaidName) throws IOException {
        return new GateInput(RAW_REQUIREMENT, fixture(jsonName), fixtureText(plantUmlName), fixtureText(mermaidName));
    }

    private ObjectNode fixture(String name) throws IOException {
        return (ObjectNode) objectMapper.readTree(
                new ClassPathResource("fixtures/" + name).getInputStream());
    }

    private String fixtureText(String name) throws IOException {
        return new String(new ClassPathResource("fixtures/" + name).getInputStream().readAllBytes(),
                java.nio.charset.StandardCharsets.UTF_8);
    }

    private static void assertHasRule(List<GateIssue> issues, String ruleId) {
        assertTrue(issues.stream().anyMatch(issue -> ruleId.equals(issue.ruleId())),
                () -> "expected rule " + ruleId + " but got " + issues);
    }
}
