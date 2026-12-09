package com.reqforge.service.gate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/** GateIssueFormatter 的 Prompt 上下文格式测试。 */
class GateIssueFormatterTest {

    private final GateIssueFormatter formatter = new GateIssueFormatter();

    @Test
    void emptyIssuesProducePassMessage() {
        assertEquals("【确定性门禁结果】通过，无需修复。", formatter.format(List.of()));
    }

    @Test
    void issueOutputContainsStableRulePathAndRepairBoundary() {
        GateIssue issue = new GateIssue("REQUIREMENT_ID_DUPLICATE", GateIssue.Severity.ERROR,
                "$.functionalRequirements[1].requirementId", "ID 重复。", "唯一 ID", "FR-001", "修改 ID");

        String formatted = formatter.format(List.of(issue));

        assertTrue(formatted.contains("REQUIREMENT_ID_DUPLICATE"));
        assertTrue(formatted.contains("$.functionalRequirements[1].requirementId"));
        assertTrue(formatted.contains("不要凭空新增需求"));
    }
}
