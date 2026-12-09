package com.reqforge.common.error;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.reqforge.common.api.Result;
import com.reqforge.common.trace.TraceIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;

/** 验证异常处理器把不同异常转换为统一的 HTTP 状态和响应结构。 */
class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    /** 已知业务错误应保留其业务码、对应 HTTP 状态和当前 traceId。 */
    @Test
    void businessErrorUsesStandardResultAndHttpStatus() {
        // Given：模拟过滤器已把当前请求编号放进日志上下文。
        MDC.put(TraceIdFilter.MDC_KEY, "trace-business");
        try {
            // When：业务代码抛出带业务码的异常，由全局处理器转换响应。
            ResponseEntity<Result<Void>> response = handler.handleBusinessException(
                    new BusinessException(ErrorCode.BUSINESS_ERROR));

            // Then：HTTP 状态、业务码和追踪编号都应与异常/当前请求一致。
            assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, response.getStatusCode());
            assertEquals(ErrorCode.BUSINESS_ERROR.getCode(), response.getBody().getCode());
            assertEquals("trace-business", response.getBody().getTraceId());
        } finally {
            // 每个测试方法共享同一线程，手动清理 MDC，避免测试间状态相互影响。
            MDC.remove(TraceIdFilter.MDC_KEY);
        }
    }

    /** 未知异常可写入服务端日志用于定位，但原始内部消息不能返回客户端。 */
    @Test
    void unexpectedErrorDoesNotExposeInternalMessage() {
        // Given：准备请求对象和一条含内部信息的未预期异常。
        HttpServletRequest request = new MockHttpServletRequest("GET", "/example");
        // When：调用兜底异常处理分支。
        ResponseEntity<Result<Void>> response = handler.handleUnexpectedException(
                new IllegalStateException("sensitive internal detail"), request);

        // Then：客户端只收到通用服务端错误说明，不会看到异常的原始内容。
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());
        assertEquals(ErrorCode.INTERNAL_ERROR.getMessage(), response.getBody().getMessage());
    }
}
