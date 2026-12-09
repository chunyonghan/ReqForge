package com.reqforge.service.gate;

import java.util.List;

/**
 * 门禁统一结果对象。
 *
 * <p>只要存在一条 ERROR，结果就是失败；通过时 issues 为空。
 * 这样 Graph 编排可以先判断 passed，再把 issues 原样交给修复节点。</p>
 */
public final class GateResult {

    private final List<GateIssue> issues;

    public GateResult(List<GateIssue> issues) {
        this.issues = List.copyOf(issues == null ? List.of() : issues);
    }

    public boolean passed() {
        return issues.stream().noneMatch(issue -> issue.severity() == GateIssue.Severity.ERROR);
    }

    public boolean isPassed() {
        return passed();
    }

    public List<GateIssue> issues() {
        return issues;
    }

    public List<GateIssue> getIssues() {
        return issues;
    }
}
