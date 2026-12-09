package com.reqforge.service.gate;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;

/**
 * 确定性门禁边界，返回冻结契约 GateResult(passed, issues)。
 * 学习映射：第 24 章参数校验、第 26 章统一错误返回。
 * 通过只能说明所执行范围内的检查未发现问题，不代表需求业务含义正确。
 */
public interface QualityGateService {
    /** Writer 已生成两张图后使用：先查 JSON 与引用，通过后再检查两张图。 */
    GateResult validate(GateInput input);

    /** Extractor 独立修复循环使用，只检查 JSON 与原文，不要求此时已经生成图。 */
    GateResult validateRequirements(String rawRequirement, JsonNode requirementJson);

    /** Writer 独立修复循环使用，只检查已生成图代码；结果不代表 JSON 已通过。 */
    GateResult validateDiagrams(String usecaseCode, String flowchartCode);

    /** 兼容只消费问题列表的内部调用方，所有规则仍由 validate 统一执行。 */
    default List<GateIssue> validateIssues(GateInput input) {
        return validate(input).issues();
    }
}
