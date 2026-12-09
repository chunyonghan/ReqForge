package com.reqforge.ai.evaluation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.reqforge.service.gate.GateInput;
import com.reqforge.service.gate.GateIssue;
import com.reqforge.service.gate.GateResult;
import com.reqforge.service.gate.QualityGateService;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * 只读评测器协议测试。
 *
 * <p>问题：评测器如果偷偷改变生成流程，四组对照就会被污染。
 * 不这么做会怎样：A/D 结果可能因为评测而多出模型调用或修复。
 * 如何验证：注入只计数的门禁 fake，断言只调用两个门禁方法且产物内容原样返回判定。
 * 大白话：拿已经交上来的答案检查两遍，不让检查动作回到答题现场。</p>
 */
class ReadOnlyEvaluationValidatorTest {

    @Test
    void validatesAlreadyGeneratedArtifactsWithoutModelDependency() throws Exception {
        GateSpy gate = new GateSpy();
        ReadOnlyEvaluationValidationResult result = new ReadOnlyEvaluationValidator(gate)
                .validate("用户提交订单。", new ObjectMapper().createObjectNode(),
                        "# SRS", "@startuml\n@enduml", "flowchart TD\nA[开始]");

        assertTrue(result.artifactShapeComplete());
        assertTrue(result.requirementGateResult().passed());
        assertTrue(result.diagramGateResult().passed());
        assertTrue(result.passed());
        assertEquals(1, gate.requirementCalls);
        assertEquals(1, gate.diagramCalls);
    }

    @Test
    void malformedArtifactsRemainVisibleAsFailedEvaluation() {
        GateSpy gate = new GateSpy();
        ReadOnlyEvaluationValidationResult result = new ReadOnlyEvaluationValidator(gate)
                .validate("用户提交订单。", null, "", null, null);

        assertFalse(result.artifactShapeComplete());
        assertFalse(result.passed());
        assertEquals(1, gate.requirementCalls);
        assertEquals(1, gate.diagramCalls);
    }

    private static final class GateSpy implements QualityGateService {
        private int requirementCalls;
        private int diagramCalls;

        @Override
        public GateResult validate(GateInput input) {
            throw new AssertionError("read-only validator must call split checks");
        }

        @Override
        public GateResult validateRequirements(String rawRequirement,
                                               com.fasterxml.jackson.databind.JsonNode requirementJson) {
            requirementCalls++;
            return new GateResult(List.of());
        }

        @Override
        public GateResult validateDiagrams(String usecaseCode, String flowchartCode) {
            diagramCalls++;
            return new GateResult(List.of());
        }
    }
}
