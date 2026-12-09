package com.reqforge.workflow;

import com.reqforge.common.api.Result;
import jakarta.validation.Valid;
import org.slf4j.MDC;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 端到端工作流演示入口。
 *
 * <p>解决的问题：让用户用一次 HTTP 请求观察 Extractor、Writer、Reviewer 和回流结果，
 * 同时保留 runId、路由历史和各节点门禁结果供调试和论文截图使用。</p>
 *
 * <p>课程映射：第 31 章分层接口；笔记外知识：长耗时 Agent 工作流的同步 MVP 接口。
 * 当前没有把任务放入消息队列，后续企业版可在此层增加异步任务表。</p>
 */
@RestController
@RequestMapping(path = "/api/v1/workflow", produces = MediaType.APPLICATION_JSON_VALUE)
public class WorkflowController {

    private final ReqForgeWorkflowService workflowService;

    public WorkflowController(ReqForgeWorkflowService workflowService) {
        this.workflowService = workflowService;
    }

    /** 执行一条自然语言需求的完整生成—审查闭环。 */
    @PostMapping(path = "/run", consumes = MediaType.APPLICATION_JSON_VALUE)
    public Result<WorkflowResult> run(@Valid @RequestBody WorkflowRequest request) {
        return Result.success(workflowService.execute(request.runId(), request.rawRequirement()), traceId());
    }

    /** 查询当前进程内最后一个检查点；持久化恢复留给模块 6。 */
    @GetMapping("/{runId}/checkpoint")
    public Result<WorkflowCheckpoint> checkpoint(@PathVariable String runId) {
        return Result.success(workflowService.latestCheckpoint(runId).orElse(null), traceId());
    }

    private static String traceId() {
        return MDC.get("traceId");
    }
}
