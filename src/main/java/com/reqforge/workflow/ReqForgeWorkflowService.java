package com.reqforge.workflow;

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
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * ReqForge 核心工作流控制器：Extractor → Writer → Reviewer Lite → 有界回流。
 *
 * <p>解决的问题：把三个独立节点串成可观察、可停止的闭环，并明确每条 Reviewer 意见
 * 应该回到哪个节点。这里使用项目内的轻量状态机，不依赖未经验证的 Graph 框架 API；
 * {@link WorkflowCheckpointStore} 当前只记录执行进度；后续支持重启恢复时，
 * 还需要保存产物、输入和恢复位置，不能只替换存储实现就宣称完成持久化。</p>
 *
 * <p>不这么做会怎样：节点只能分别调用，错误无法自动回流；如果没有轮次和重复问题检测，
 * 模型修复会无限调用并不断增加 Token 成本。</p>
 *
 * <p>课程映射：第 29 章 StateGraph 的状态、节点和条件边；第 8 章有界重试与降级；
 * 笔记外知识：用显式 Java 状态机实现 Graph 的最小可替代骨架。</p>
 */
@Service
public class ReqForgeWorkflowService {

    private final ExtractorNode extractorNode;
    private final WriterNode writerNode;
    private final ReviewerLiteNode reviewerNode;
    private final WorkflowCheckpointStore checkpointStore;
    private final AgentMetrics metrics;
    private final int maxRepairRounds;

    @Autowired
    public ReqForgeWorkflowService(ExtractorNode extractorNode,
                                   WriterNode writerNode,
                                   ReviewerLiteNode reviewerNode,
                                   WorkflowCheckpointStore checkpointStore,
                                   AgentMetrics metrics,
                                   @Value("${reqforge.workflow.max-review-rounds:2}") int maxRepairRounds) {
        if (maxRepairRounds < 0 || maxRepairRounds > 3) {
            throw new IllegalArgumentException("workflow max-review-rounds must be between 0 and 3");
        }
        this.extractorNode = extractorNode;
        this.writerNode = writerNode;
        this.reviewerNode = reviewerNode;
        this.checkpointStore = checkpointStore;
        this.metrics = metrics;
        this.maxRepairRounds = maxRepairRounds;
    }

    /** 生成新的 runId 并执行一条端到端任务。 */
    public WorkflowResult execute(String rawRequirement) {
        return execute(UUID.randomUUID().toString(), rawRequirement);
    }

    /** 使用调用方提供的 runId 执行，便于接口重试和后续幂等扩展。 */
    public WorkflowResult execute(String runId, String rawRequirement) {
        String actualRunId = runId == null || runId.isBlank()
                ? UUID.randomUUID().toString() : runId.trim();
        long start = System.nanoTime();
        List<String> history = new ArrayList<>();
        history.add("start");

        ExtractorResult extractor = extractorNode.execute(rawRequirement);
        history.add("extractor:" + extractor.status().name().toLowerCase());
        checkpointStore.save(new WorkflowCheckpoint(actualRunId, 0, "extractor",
                extractor.status(), "Extractor 完成"));
        if (!extractor.succeeded()) {
            return finish(actualRunId, extractor.status(), extractor, null, null,
                    history, 0, extractor.failureMessage(), start);
        }

        WriterResult writer = writerNode.execute(extractor.requirementJson());
        history.add("writer:" + writer.status().name().toLowerCase());
        checkpointStore.save(new WorkflowCheckpoint(actualRunId, 0, "writer",
                writer.status(), "Writer 完成"));
        if (!writer.succeeded()) {
            return finish(actualRunId, writer.status(), extractor, writer, null,
                    history, 0, writer.failureMessage(), start);
        }

        ReviewResult reviewer = null;
        Set<String> previousIssueSignature = Set.of();
        for (int round = 0; round <= maxRepairRounds; round++) {
            reviewer = reviewerNode.execute(new ReviewerInput(rawRequirement,
                    extractor.requirementJson(), writer.srsText(), writer.usecaseCode(), writer.flowchartCode()));
            history.add("reviewer_lite:" + reviewer.status().name().toLowerCase());
            checkpointStore.save(new WorkflowCheckpoint(actualRunId, round, "reviewer_lite",
                    reviewer.status(), reviewer.summary()));

            if (reviewer.status() != NodeStatus.SUCCESS) {
                return finish(actualRunId, NodeStatus.DEGRADED, extractor, writer, reviewer,
                        history, round, reviewer.failureMessage(), start);
            }
            List<ReviewIssue> blockingIssues = reviewer.blockingIssues();
            if (blockingIssues.isEmpty()) {
                history.add("end:success");
                return finish(actualRunId, NodeStatus.SUCCESS, extractor, writer, reviewer,
                        history, round, "", start);
            }

            Set<String> currentSignature = issueSignature(blockingIssues);
            if (!previousIssueSignature.isEmpty() && currentSignature.equals(previousIssueSignature)) {
                history.add("end:unchanged_review_issues");
                return finish(actualRunId, NodeStatus.DEGRADED, extractor, writer, reviewer,
                        history, round, "连续两轮 Reviewer 问题没有减少。", start);
            }
            previousIssueSignature = currentSignature;
            if (round == maxRepairRounds) {
                history.add("end:repair_budget_exhausted");
                return finish(actualRunId, NodeStatus.DEGRADED, extractor, writer, reviewer,
                        history, round, "Reviewer 修复轮次耗尽。", start);
            }

            Route route = chooseRoute(blockingIssues);
            if (route == Route.NONE) {
                history.add("end:human_review_required");
                return finish(actualRunId, NodeStatus.DEGRADED, extractor, writer, reviewer,
                        history, round, "Reviewer 问题没有明确的自动修复节点。", start);
            }
            history.add("reviewer_lite->" + route.name().toLowerCase());
            if (route == Route.EXTRACTOR) {
                extractor = extractorNode.repair(rawRequirement, extractor.requirementJson(),
                        blockingIssues.stream().filter(ReviewIssue::targetsExtractor).toList());
                history.add("extractor:review_repair:" + extractor.status().name().toLowerCase());
                if (!extractor.succeeded()) {
                    return finish(actualRunId, extractor.status(), extractor, writer, reviewer,
                            history, round + 1, extractor.failureMessage(), start);
                }
            }
            // 带上旧产物和明确的审核意见，避免把“修复”退化为无提示地重新生成。
            // Extractor 回流后传入最新 JSON，Writer 同步受影响的内容；仅 Writer 回流时 JSON 不变。
            // 两类意见同时存在时分别交给所属节点，门禁与 Reviewer 会再次检查修改结果。
            writer = writerNode.repair(extractor.requirementJson(), writer,
                    blockingIssues.stream().filter(ReviewIssue::targetsWriter).toList());
            history.add("writer:review_repair:" + writer.status().name().toLowerCase());
            if (!writer.succeeded()) {
                return finish(actualRunId, writer.status(), extractor, writer, reviewer,
                        history, round + 1, writer.failureMessage(), start);
            }
        }
        return finish(actualRunId, NodeStatus.DEGRADED, extractor, writer, reviewer,
                history, maxRepairRounds, "工作流未得到终态。", start);
    }

    public java.util.Optional<WorkflowCheckpoint> latestCheckpoint(String runId) {
        return checkpointStore.find(runId);
    }

    private Route chooseRoute(List<ReviewIssue> issues) {
        if (issues.stream().anyMatch(ReviewIssue::targetsExtractor)) {
            return Route.EXTRACTOR;
        }
        if (issues.stream().anyMatch(ReviewIssue::targetsWriter)) {
            return Route.WRITER;
        }
        return Route.NONE;
    }

    private Set<String> issueSignature(List<ReviewIssue> issues) {
        Set<String> result = new HashSet<>();
        issues.forEach(issue -> result.add(issue.issueType() + "|"
                + issue.targetNode() + "|" + issue.description()));
        return result;
    }

    private WorkflowResult finish(String runId, NodeStatus status, ExtractorResult extractor,
                                  WriterResult writer, ReviewResult reviewer, List<String> history,
                                  int rounds, String message, long start) {
        WorkflowResult result = new WorkflowResult(runId, status, extractor, writer, reviewer,
                history, rounds, message);
        checkpointStore.save(new WorkflowCheckpoint(runId, rounds, "end", status, message));
        metrics.recordNodeCall("workflow", status.name().toLowerCase(), elapsedMs(start));
        return result;
    }

    private static long elapsedMs(long start) {
        return Math.max(0, (System.nanoTime() - start) / 1_000_000);
    }

    private enum Route {
        EXTRACTOR,
        WRITER,
        NONE
    }
}
