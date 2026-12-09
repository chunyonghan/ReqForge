package com.reqforge.ai.api;

import jakarta.validation.constraints.NotBlank;

/** D 组评测接口请求；原始需求必须原样传入，不在 Controller 层改写。 */
public record DGroupRequest(
        @NotBlank(message = "rawRequirement must not be blank") String rawRequirement) {
}
