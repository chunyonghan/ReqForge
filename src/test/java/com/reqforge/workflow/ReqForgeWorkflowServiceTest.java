package com.reqforge.workflow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.reqforge.ai.extractor.ExtractorNode;
import com.reqforge.ai.extractor.ExtractorResult;
import com.reqforge.ai.model.NodeStatus;
import com.reqforge.ai.reviewer.ReviewIssue;
import com.reqforge.ai.reviewer.ReviewResult;
import com.reqforge.ai.reviewer.ReviewerInput;
import com.reqforge.ai.reviewer.ReviewerLiteNode;
import com.reqforge.ai.writer.WriterNode;
import com.reqforge.ai.writer.WriterResult;
import com.reqforge.common.metrics.AgentMetrics;
import com.reqforge.service.gate.GateResult;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * 工作流状态机单测：验证语义意见的目标路由、旧产物传递和有界回流。
 * 使用 Mock 节点，不调用外部模型；节点测试另行验证意见进入真实 Prompt 及门禁。
 * 学习映射：第 28/29 章条件边与 Reflection；笔记外知识：跨节点回流的数据契约测试。
 */
class ReqForgeWorkflowServiceTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void successfulNodesReachEndWithoutRepair() {
        ExtractorNode extractor = mock(ExtractorNode.class);
        WriterNode writer = mock(WriterNode.class);
        ReviewerLiteNode reviewer = mock(ReviewerLiteNode.class);
        ExtractorResult extracted = extracted();
        WriterResult written = written();
        when(extractor.execute("管理员提交需求")).thenReturn(extracted);
        when(writer.execute(any())).thenReturn(written);
        when(reviewer.execute(any())).thenReturn(new ReviewResult(
                NodeStatus.SUCCESS, "通过", List.of(), 0, null));

        WorkflowResult result = service(extractor, writer, reviewer).execute("run-1", "管理员提交需求");

        assertTrue(result.succeeded());
        assertEquals(0, result.repairRounds());
        assertTrue(result.routeHistory().contains("end:success"));
        verify(writer, never()).repair(any(), any(), any());
    }

    @Test
    void writerIssueRoutesBackOnceAndStopsAfterSuccess() {
        ExtractorNode extractor = mock(ExtractorNode.class);
        WriterNode writer = mock(WriterNode.class);
        ReviewerLiteNode reviewer = mock(ReviewerLiteNode.class);
        ExtractorResult initial = extracted();
        WriterResult previous = written();
        when(extractor.execute("管理员提交需求")).thenReturn(initial);
        when(writer.execute(any())).thenReturn(previous);
        when(writer.repair(any(), any(), any())).thenReturn(written());
        ReviewIssue issue = new ReviewIssue("MISSING_ACTION", "ERROR", "WRITER",
                "图遗漏提交动作", "管理员提交需求", "补充用例");
        when(reviewer.execute(any())).thenReturn(
                new ReviewResult(NodeStatus.SUCCESS, "需要修复", List.of(issue), 0, null),
                new ReviewResult(NodeStatus.SUCCESS, "通过", List.of(), 0, null));

        WorkflowResult result = service(extractor, writer, reviewer).execute("run-2", "管理员提交需求");

        assertTrue(result.succeeded());
        assertEquals(1, result.repairRounds());
        assertTrue(result.routeHistory().contains("reviewer_lite->writer"));
        verify(writer).repair(initial.requirementJson(), previous, List.of(issue));
        verify(writer, times(1)).execute(any());
        verify(extractor, never()).repair(any(), any(), any());
    }

    /** 两种意见同时出现时先修需求，再把新 JSON 与 Writer 意见传给 Writer。 */
    @Test
    void mixedIssuesRepairExtractorFirstAndPassUpdatedRequirementToWriterAndReviewer() {
        ExtractorNode extractor = mock(ExtractorNode.class);
        WriterNode writer = mock(WriterNode.class);
        ReviewerLiteNode reviewer = mock(ReviewerLiteNode.class);
        ExtractorResult initial = extracted();
        ExtractorResult corrected = new ExtractorResult(NodeStatus.SUCCESS,
                objectMapper.createObjectNode().put("revision", "corrected"),
                new GateResult(List.of()), 0, null);
        WriterResult previous = written();
        ReviewIssue extractionIssue = new ReviewIssue("MISSING_ACTION", "ERROR", "EXTRACTOR",
                "补充遗漏的需求", "管理员提交需求", "从原文补齐");
        ReviewIssue writingIssue = new ReviewIssue("MISSING_ACTION", "ERROR", "WRITER",
                "补充遗漏的图元素", "管理员提交需求", "同步图元素");
        when(extractor.execute("管理员提交需求")).thenReturn(initial);
        when(extractor.repair(any(), any(), any())).thenReturn(corrected);
        when(writer.execute(any())).thenReturn(previous);
        when(writer.repair(any(), any(), any())).thenReturn(written());
        when(reviewer.execute(any())).thenReturn(
                new ReviewResult(NodeStatus.SUCCESS, "需修复", List.of(extractionIssue, writingIssue), 0, null),
                new ReviewResult(NodeStatus.SUCCESS, "通过", List.of(), 0, null));

        WorkflowResult result = service(extractor, writer, reviewer).execute("管理员提交需求");

        assertTrue(result.succeeded());
        verify(extractor).repair("管理员提交需求", initial.requirementJson(), List.of(extractionIssue));
        verify(writer).repair(corrected.requirementJson(), previous, List.of(writingIssue));
        ArgumentCaptor<ReviewerInput> inputs = ArgumentCaptor.forClass(ReviewerInput.class);
        verify(reviewer, times(2)).execute(inputs.capture());
        assertEquals(corrected.requirementJson(), inputs.getAllValues().get(1).requirementJson());
    }

    /** 审核问题连续两轮不变时，不再支付下一轮模型调用成本。 */
    @Test
    void repeatedSemanticIssuesStopAfterOneRepair() {
        ExtractorNode extractor = mock(ExtractorNode.class);
        WriterNode writer = mock(WriterNode.class);
        ReviewerLiteNode reviewer = mock(ReviewerLiteNode.class);
        when(extractor.execute(any())).thenReturn(extracted());
        when(writer.execute(any())).thenReturn(written());
        when(writer.repair(any(), any(), any())).thenReturn(written());
        ReviewIssue issue = new ReviewIssue("MISSING_ACTION", "ERROR", "WRITER",
                "相同问题", "原文", "补齐");
        when(reviewer.execute(any())).thenReturn(
                new ReviewResult(NodeStatus.SUCCESS, "需修复", List.of(issue), 0, null));

        WorkflowResult result = service(extractor, writer, reviewer).execute("管理员提交需求");

        assertEquals(NodeStatus.DEGRADED, result.status());
        assertEquals(1, result.repairRounds());
        assertTrue(result.routeHistory().contains("end:unchanged_review_issues"));
        verify(writer, times(1)).repair(any(), any(), any());
    }

    /** 每轮都换一种问题也不能突破全局 Reviewer 回流次数。 */
    @Test
    void changingSemanticIssuesStillRespectWorkflowBudget() {
        ExtractorNode extractor = mock(ExtractorNode.class);
        WriterNode writer = mock(WriterNode.class);
        ReviewerLiteNode reviewer = mock(ReviewerLiteNode.class);
        when(extractor.execute(any())).thenReturn(extracted());
        when(writer.execute(any())).thenReturn(written());
        when(writer.repair(any(), any(), any())).thenReturn(written());
        when(reviewer.execute(any())).thenReturn(
                reviewWithDescription("第一轮问题"), reviewWithDescription("第二轮问题"),
                reviewWithDescription("第三轮问题"));

        WorkflowResult result = service(extractor, writer, reviewer).execute("管理员提交需求");

        assertEquals(NodeStatus.DEGRADED, result.status());
        assertEquals(2, result.repairRounds());
        assertTrue(result.routeHistory().contains("end:repair_budget_exhausted"));
        verify(writer, times(2)).repair(any(), any(), any());
    }

    private ReviewResult reviewWithDescription(String description) {
        return new ReviewResult(NodeStatus.SUCCESS, "需修复", List.of(new ReviewIssue(
                "MISSING_ACTION", "ERROR", "WRITER", description, "原文", "补齐")), 0, null);
    }

    private ReqForgeWorkflowService service(ExtractorNode extractor, WriterNode writer,
                                             ReviewerLiteNode reviewer) {
        return new ReqForgeWorkflowService(extractor, writer, reviewer,
                new InMemoryWorkflowCheckpointStore(), new AgentMetrics(new SimpleMeterRegistry()), 2);
    }

    private ExtractorResult extracted() {
        return new ExtractorResult(NodeStatus.SUCCESS, objectMapper.createObjectNode(),
                new GateResult(List.of()), 0, null);
    }

    private WriterResult written() {
        return new WriterResult(NodeStatus.SUCCESS, "# SRS", "@startuml\n@enduml",
                "flowchart TD\nA[提交]", new GateResult(List.of()), 0, null);
    }
}
