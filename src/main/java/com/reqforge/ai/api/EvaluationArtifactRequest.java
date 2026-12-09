package com.reqforge.ai.api;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.NotBlank;

/**
 * 只读评测请求，包含已经生成的完整产物。
 * requirementJson 允许为空，以便把解析失败样本也记录为评测结果。
 */
public record EvaluationArtifactRequest(
        @NotBlank(message = "rawRequirement must not be blank") String rawRequirement,
        JsonNode requirementJson,
        String srsText,
        String usecaseCode,
        String flowchartCode) {
}
