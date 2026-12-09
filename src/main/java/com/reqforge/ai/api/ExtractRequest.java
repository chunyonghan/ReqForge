package com.reqforge.ai.api;

import jakarta.validation.constraints.NotBlank;

/** Extractor HTTP 请求，保留原始需求文本，不在接入层改写内容。 */
public record ExtractRequest(
        @NotBlank(message = "rawRequirement must not be blank") String rawRequirement) {
}
