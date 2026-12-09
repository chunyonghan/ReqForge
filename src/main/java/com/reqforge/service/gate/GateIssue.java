package com.reqforge.service.gate;

/**
 * 一条可重复、可定位的确定性门禁问题。
 *
 * <p>字段命名同时覆盖门禁契约中的 ruleId/path 和实现提示词中的 ruleName/fieldPath。
 * {@link #ruleName()}、{@link #fieldPath()} 是兼容性别名，避免后续修复 Prompt 依赖某一种叫法。</p>
 */
public record GateIssue(
        String ruleId,
        Severity severity,
        String path,
        String message,
        String expected,
        String actual,
        String suggestion) {

    public GateIssue {
        if (ruleId == null || ruleId.isBlank()) {
            throw new IllegalArgumentException("ruleId must not be blank");
        }
        if (severity == null) {
            throw new IllegalArgumentException("severity must not be null");
        }
        if (path == null || path.isBlank()) {
            throw new IllegalArgumentException("path must not be blank");
        }
        if (message == null || message.isBlank()) {
            throw new IllegalArgumentException("message must not be blank");
        }
    }

    public String ruleName() {
        return ruleId;
    }

    public String fieldPath() {
        return path;
    }

    public enum Severity {
        ERROR
    }
}
