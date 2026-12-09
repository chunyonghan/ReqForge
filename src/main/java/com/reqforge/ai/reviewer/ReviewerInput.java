package com.reqforge.ai.reviewer;

import com.fasterxml.jackson.databind.JsonNode;

/** Reviewer Lite 的只读输入快照，保证审查同时看到原文、结构化需求和 Writer 产物。 */
public record ReviewerInput(
        String rawRequirement,
        JsonNode requirementJson,
        String srsText,
        String usecaseCode,
        String flowchartCode) {

    public ReviewerInput {
        if (rawRequirement == null || rawRequirement.isBlank()) {
            throw new IllegalArgumentException("rawRequirement must not be blank");
        }
        if (requirementJson == null || !requirementJson.isObject()) {
            throw new IllegalArgumentException("requirementJson must be an object");
        }
        if (srsText == null || srsText.isBlank()
                || usecaseCode == null || usecaseCode.isBlank()
                || flowchartCode == null || flowchartCode.isBlank()) {
            throw new IllegalArgumentException("writer artifacts must not be blank");
        }
    }
}
