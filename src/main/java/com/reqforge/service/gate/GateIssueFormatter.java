package com.reqforge.service.gate;

import java.util.List;

/**
 * 把门禁问题转换成修复节点可以直接读取的文本上下文。
 *
 * <p>格式固定、字段完整，便于日志、Prompt 和论文实验记录复用。
 * 这里只格式化确定性错误，不添加模型自己的推测，避免修复上下文污染。</p>
 */
public class GateIssueFormatter {

    public String format(GateResult result) {
        return result == null ? format(List.of()) : format(result.issues());
    }

    public String format(List<GateIssue> issues) {
        if (issues == null || issues.isEmpty()) {
            return "【确定性门禁结果】通过，无需修复。";
        }
        StringBuilder builder = new StringBuilder("【确定性门禁问题】\n");
        for (int i = 0; i < issues.size(); i++) {
            GateIssue issue = issues.get(i);
            builder.append(i + 1)
                    .append(". ruleId=").append(issue.ruleId())
                    .append("; severity=").append(issue.severity())
                    .append("; path=").append(issue.path())
                    .append("; message=").append(issue.message())
                    .append("; expected=").append(valueOrNull(issue.expected()))
                    .append("; actual=").append(valueOrNull(issue.actual()))
                    .append("; suggestion=").append(valueOrNull(issue.suggestion()))
                    .append('\n');
        }
        builder.append("修复边界：只修改问题指出的结构或图代码；不要凭空新增需求、规则、数值或关系。\n")
                .append("修复后必须重新执行全部确定性门禁。\n");
        return builder.toString();
    }

    private static String valueOrNull(String value) {
        return value == null || value.isBlank() ? "null" : value;
    }
}
