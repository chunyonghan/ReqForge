package com.reqforge.ai.reviewer;

import java.util.Locale;

/** 一条需要人工理解或回流修复的语义审查意见。 */
public record ReviewIssue(
        String issueType,
        String severity,
        String targetNode,
        String description,
        String evidence,
        String suggestion) {

    public ReviewIssue {
        issueType = normalize(issueType, "SEMANTIC_REVIEW");
        severity = normalize(severity, "INFO");
        targetNode = normalize(targetNode, "NONE");
        if (description == null || description.isBlank()) {
            throw new IllegalArgumentException("review issue description must not be blank");
        }
        evidence = evidence == null ? "" : evidence;
        suggestion = suggestion == null ? "" : suggestion;
    }

    public boolean blocksWorkflow() {
        return "ERROR".equals(severity);
    }

    public boolean targetsExtractor() {
        return "EXTRACTOR".equals(targetNode);
    }

    public boolean targetsWriter() {
        return "WRITER".equals(targetNode);
    }

    private static String normalize(String value, String fallback) {
        return value == null || value.isBlank()
                ? fallback
                : value.trim().toUpperCase(Locale.ROOT);
    }
}
