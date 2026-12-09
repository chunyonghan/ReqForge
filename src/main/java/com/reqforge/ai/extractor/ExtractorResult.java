package com.reqforge.ai.extractor;

import com.fasterxml.jackson.databind.JsonNode;
import com.reqforge.ai.model.NodeStatus;
import com.reqforge.service.gate.GateResult;

/** Extractor 节点的可审查结果，包含结构化结果、门禁结果和修复轮次。 */
public record ExtractorResult(
        NodeStatus status,
        JsonNode requirementJson,
        GateResult gateResult,
        int repairRounds,
        String failureMessage) {

    public ExtractorResult {
        if (status == null || repairRounds < 0) {
            throw new IllegalArgumentException("status and repairRounds are invalid");
        }
    }

    public boolean succeeded() {
        return status == NodeStatus.SUCCESS && gateResult != null && gateResult.passed();
    }
}
