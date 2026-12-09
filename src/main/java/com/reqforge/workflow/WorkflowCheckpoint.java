package com.reqforge.workflow;

import com.reqforge.ai.model.NodeStatus;

/**
 * 内存型工作流检查点。
 *
 * <p>它只保存当前节点、轮次和状态，便于调试与后续接入持久化 Checkpointer；
 * 本阶段不承担模块 6 的进程重启恢复和人工审核持久化。</p>
 */
public record WorkflowCheckpoint(
        String runId,
        int round,
        String route,
        NodeStatus status,
        String message) {

    public WorkflowCheckpoint {
        if (runId == null || runId.isBlank() || round < 0 || route == null || route.isBlank()
                || status == null) {
            throw new IllegalArgumentException("invalid workflow checkpoint");
        }
        message = message == null ? "" : message;
    }
}
