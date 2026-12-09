package com.reqforge.ai.model;

/**
 * 模型返回的一次工具调用请求。
 *
 * <p>这里只保存经过客户端解析的最小信息，不把原始 HTTP 响应带入业务层；
 * 参数仍是 JSON 字符串，交给具体工具做白名单和字段校验。</p>
 */
public record ModelToolCall(String id, String name, String argumentsJson) {

    public ModelToolCall {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("tool call id must not be blank");
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("tool call name must not be blank");
        }
        if (argumentsJson == null || argumentsJson.isBlank()) {
            throw new IllegalArgumentException("tool call arguments must not be blank");
        }
    }
}
