package com.reqforge.ai.evaluation;

import com.fasterxml.jackson.databind.JsonNode;
import com.reqforge.service.gate.QualityGateService;
import org.springframework.stereotype.Service;
import org.springframework.context.annotation.Profile;

/**
 * 7A 四组统一只读门禁。
 *
 * <p>解决问题：生成流程和评测流程必须分离，尤其是 A/D 组不能看到门禁反馈。
 * 不这么做会怎样：把“评测”变成隐藏的修复环节，C 与基线比较就不再公平。
 * 如何验证：调用此服务只依赖已经生成的四类产物，代码没有 ChatModelClient，也没有
 * 任何重试或修复分支。大白话：模型交卷后再由独立阅卷器检查，不把答案退回去重做。</p>
 *
 * <p>学习映射：课程第 22 章离线评测、第 24 章确定性校验；笔记外知识：评测组件应是
 * 纯函数式的只读边界，避免观察行为改变被测系统。</p>
 */
@Service
// 学习映射：第 8 章配置隔离。统一阅卷服务与实验接口一起按需加载。
@Profile("evaluation")
public class ReadOnlyEvaluationValidator {

    private final QualityGateService qualityGate;

    public ReadOnlyEvaluationValidator(QualityGateService qualityGate) {
        this.qualityGate = qualityGate;
    }

    /**
     * 对生成物做一次需求门禁和一次图门禁，不把问题回传给任何生成节点。
     */
    public ReadOnlyEvaluationValidationResult validate(String rawRequirement,
                                                       JsonNode requirementJson,
                                                       String srsText,
                                                       String usecaseCode,
                                                       String flowchartCode) {
        boolean shapeComplete = requirementJson != null && requirementJson.isObject()
                && hasText(srsText) && hasText(usecaseCode) && hasText(flowchartCode);
        var requirementResult = qualityGate.validateRequirements(rawRequirement, requirementJson);
        var diagramResult = qualityGate.validateDiagrams(usecaseCode, flowchartCode);
        return new ReadOnlyEvaluationValidationResult(shapeComplete, requirementResult,
                diagramResult, shapeComplete && requirementResult.passed() && diagramResult.passed());
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
