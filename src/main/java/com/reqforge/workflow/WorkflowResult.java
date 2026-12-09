package com.reqforge.workflow;

import com.reqforge.ai.extractor.ExtractorResult;
import com.reqforge.ai.model.NodeStatus;
import com.reqforge.ai.reviewer.ReviewResult;
import com.reqforge.ai.writer.WriterResult;
import java.util.List;

/** 端到端工作流的可审查快照。 */
public record WorkflowResult(
        String runId,
        NodeStatus status,
        ExtractorResult extractor,
        WriterResult writer,
        ReviewResult reviewer,
        List<String> routeHistory,
        int repairRounds,
        String failureMessage) {

    public WorkflowResult {
        if (runId == null || runId.isBlank() || status == null || repairRounds < 0) {
            throw new IllegalArgumentException("invalid workflow result");
        }
        routeHistory = List.copyOf(routeHistory == null ? List.of() : routeHistory);
        failureMessage = failureMessage == null ? "" : failureMessage;
    }

    public boolean succeeded() {
        return status == NodeStatus.SUCCESS
                && extractor != null && extractor.succeeded()
                && writer != null && writer.succeeded()
                && reviewer != null && reviewer.succeeded();
    }
}
