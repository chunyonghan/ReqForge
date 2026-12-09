package com.reqforge.common.trace;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * 验证请求追踪编号的三种入口情况以及线程日志上下文的清理行为。
 * 每个测试通过 Spring 提供的 Mock Servlet 对象在本地模拟 HTTP 请求，不启动真实端口。
 */
class TraceIdFilterTest {

    private final TraceIdFilter filter = new TraceIdFilter();

    /** 合规编号应在请求属性和响应头中保持一致，并在过滤结束后清除 MDC。 */
    @Test
    void preservesValidIncomingTraceIdAndCleansMdc() throws Exception {
        // Given：客户端传入符合允许字符集的追踪编号。
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(TraceIdFilter.HEADER_NAME, "trace-abc_123");
        MockHttpServletResponse response = new MockHttpServletResponse();

        // When：让请求通过过滤器；MockFilterChain 模拟后续 Servlet/Spring 处理链。
        filter.doFilter(request, response, new MockFilterChain());

        // Then：上下游能读到同一编号，且过滤结束后的当前线程不再保留编号。
        assertEquals("trace-abc_123", response.getHeader(TraceIdFilter.HEADER_NAME));
        assertEquals("trace-abc_123", request.getAttribute(TraceIdFilter.REQUEST_ATTRIBUTE));
        assertNull(MDC.get(TraceIdFilter.MDC_KEY));
    }

    /** 没有传入编号时应自动创建一个合法编号并回传给客户端。 */
    @Test
    void generatesTraceIdWhenHeaderIsMissing() throws Exception {
        // Given：请求头中没有 X-Trace-Id。
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        // When：通过过滤器执行请求。
        filter.doFilter(request, response, new MockFilterChain());

        // Then：响应包含非空且符合过滤器字符规则的编号，MDC 已被清理。
        String traceId = response.getHeader(TraceIdFilter.HEADER_NAME);
        assertNotNull(traceId);
        assertTrue(traceId.matches("[A-Za-z0-9._-]{1,64}"));
        assertNull(MDC.get(TraceIdFilter.MDC_KEY));
    }

    /** 含换行等不安全字符的客户端编号不能进入响应头或日志上下文。 */
    @Test
    void replacesInvalidIncomingTraceId() throws Exception {
        // Given：模拟恶意或格式错误的编号，其中换行可能破坏日志或 Header 格式。
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(TraceIdFilter.HEADER_NAME, "bad\ntrace");
        MockHttpServletResponse response = new MockHttpServletResponse();

        // When：过滤器校验编号并继续处理请求。
        filter.doFilter(request, response, new MockFilterChain());

        // Then：非法值被替换成安全编号，且线程局部日志上下文没有残留。
        String traceId = response.getHeader(TraceIdFilter.HEADER_NAME);
        assertNotNull(traceId);
        assertTrue(traceId.matches("[A-Za-z0-9._-]{1,64}"));
        assertNull(MDC.get(TraceIdFilter.MDC_KEY));
    }
}
