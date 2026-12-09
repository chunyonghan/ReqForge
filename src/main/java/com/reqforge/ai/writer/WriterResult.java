package com.reqforge.ai.writer;

import com.reqforge.ai.model.NodeStatus;
import com.reqforge.service.gate.GateResult;

/** Writer 节点的可审查结果，保存 SRS、两张图和确定性门禁结果。 */
public record WriterResult(
        NodeStatus status,
        String srsText,
        String usecaseCode,
        String flowchartCode,
        GateResult gateResult,
        int repairRounds,
        String failureMessage) {

    public WriterResult {
        if (status == null || repairRounds < 0) {
            throw new IllegalArgumentException("status and repairRounds are invalid");
        }
    }

    public boolean succeeded() {
        return status == NodeStatus.SUCCESS && gateResult != null && gateResult.passed();
    }
}
