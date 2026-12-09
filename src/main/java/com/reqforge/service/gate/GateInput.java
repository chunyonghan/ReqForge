package com.reqforge.service.gate;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * 确定性门禁的统一输入。
 *
 * <p>把四个输入放进一个不可变对象，可以避免调用方把原始文本、结构化 JSON 和两张图的顺序传错。
 * 这也是后续 Graph 节点之间传递门禁上下文的稳定边界。</p>
 */
public record GateInput(
        String rawRequirement,
        JsonNode requirementJson,
        String usecaseCode,
        String flowchartCode) {
}
