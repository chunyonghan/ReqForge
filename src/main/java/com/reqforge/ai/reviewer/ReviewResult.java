package com.reqforge.ai.reviewer;

import com.reqforge.ai.model.NodeStatus;
import java.util.List;

/** Reviewer Lite 的可审查结果。 */
public record ReviewResult(
        NodeStatus status,
        String summary,
        List<ReviewIssue> issues,
        int toolCallCount,
        String failureMessage) {

    public ReviewResult {
        if (status == null || toolCallCount < 0) {
            throw new IllegalArgumentException("status and toolCallCount are invalid");
        }
        summary = summary == null ? "" : summary;
        issues = List.copyOf(issues == null ? List.of() : issues);
    }

    public boolean succeeded() {
        return status == NodeStatus.SUCCESS;
    }

    public List<ReviewIssue> blockingIssues() {
        return issues.stream().filter(ReviewIssue::blocksWorkflow).toList();
    }
}
