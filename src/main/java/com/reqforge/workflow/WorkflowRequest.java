package com.reqforge.workflow;

import jakarta.validation.constraints.NotBlank;

/** 端到端工作流 HTTP 请求；runId 可选，便于调用方重试时保留业务关联号。 */
public record WorkflowRequest(
        @NotBlank(message = "rawRequirement must not be blank") String rawRequirement,
        String runId) {
}
