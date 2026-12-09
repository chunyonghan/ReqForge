package com.reqforge.ai.api;

import jakarta.validation.constraints.NotBlank;

/** A/B 组评测接口请求；原始需求不在接入层改写。 */
public record BaselinePipelineRequest(
        @NotBlank(message = "rawRequirement must not be blank") String rawRequirement) {
}
