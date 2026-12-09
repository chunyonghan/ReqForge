package com.reqforge.common.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

/** 验证统一响应工厂方法会正确填充各字段，防止接口格式发生意外变化。 */
class ResultTest {

    /** 成功场景应保留业务数据和追踪编号，并使用约定的成功码。 */
    @Test
    void successContainsDataAndTraceId() {
        // Given：准备代表业务层成功的结果和请求追踪编号。
        Result<String> result = Result.success("ready", "trace-123");

        // Then：客户端能够通过固定字段识别成功，并取回数据与追踪编号。
        assertEquals("00000", result.getCode());
        assertEquals("success", result.getMessage());
        assertEquals("ready", result.getData());
        assertEquals("trace-123", result.getTraceId());
    }

    /** 失败场景应保留错误信息及追踪编号，且不能携带成功数据。 */
    @Test
    void failureContainsNoData() {
        // Given：构造一个请求参数错误响应。
        Result<Void> result = Result.failure("10001", "Invalid request", "trace-456");

        // Then：失败响应有错误码和说明，data 明确为空。
        assertEquals("10001", result.getCode());
        assertEquals("Invalid request", result.getMessage());
        assertNull(result.getData());
        assertEquals("trace-456", result.getTraceId());
    }
}
