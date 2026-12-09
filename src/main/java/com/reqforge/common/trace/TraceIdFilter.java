package com.reqforge.common.trace;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 为每个 HTTP 请求建立统一的追踪编号，并放入日志上下文。
 *
 * <p>过滤器优先接收格式安全的 {@code X-Trace-Id} 请求头；请求方没有提供或提供了
 * 不合规内容时，服务端生成 UUID。最终编号会写入请求属性和响应头，并放入 SLF4J MDC，
 * 使请求链路内的日志自动带上同一个编号。过滤链结束后无论正常返回还是抛出异常，
 * 都在 {@code finally} 中清除线程上下文，避免线程池复用时把编号串到下一个请求。</p>
 */
@Component
public class TraceIdFilter extends OncePerRequestFilter {

    /** 客户端传入和服务端回传追踪编号所使用的 HTTP Header 名称。 */
    public static final String HEADER_NAME = "X-Trace-Id";
    /** MDC 中存放追踪编号的键；日志格式通过此键取值。 */
    public static final String MDC_KEY = "traceId";
    /** Servlet 请求属性键，供同一次请求内的其他组件读取追踪编号。 */
    public static final String REQUEST_ATTRIBUTE = TraceIdFilter.class.getName() + ".traceId";

    /**
     * 接受长度 1 到 64 的 ASCII 字母、数字、点、下划线和短横线。
     * 限制字符集可阻止换行等控制字符进入响应 Header 和日志格式。
     */
    private static final Pattern SAFE_TRACE_ID = Pattern.compile("[A-Za-z0-9._-]{1,64}");

    /**
     * 过滤请求并为本次调用建立日志上下文。
     *
     * @param request 当前 Servlet 请求
     * @param response 当前 Servlet 响应
     * @param filterChain 后续过滤器和 Spring MVC 处理链
     * @throws ServletException 过滤链中的 Servlet 处理失败时向容器传播
     * @throws IOException 请求或响应读写失败时向容器传播
     */
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain)
            throws ServletException, IOException {
        // 统一校验客户端传入的编号；无效值不沿用，避免污染 Header 和日志。
        String traceId = resolveTraceId(request.getHeader(HEADER_NAME));
        // 同时放到请求属性与响应 Header，方便服务端组件和调用方分别读取。
        request.setAttribute(REQUEST_ATTRIBUTE, traceId);
        response.setHeader(HEADER_NAME, traceId);
        // MDC 是线程级日志上下文；当前请求处理期间的日志会自动打印这个编号。
        MDC.put(MDC_KEY, traceId);
        try {
            filterChain.doFilter(request, response);
        } finally {
            // Servlet 线程会被后续请求复用，必须清理以防追踪编号串请求。
            MDC.remove(MDC_KEY);
        }
    }

    /**
     * 选择可以用于 Header 和日志的追踪编号。
     *
     * @param incomingTraceId 客户端传来的编号，可能为空或含不允许的字符
     * @return 合规的原编号；否则返回新生成的 UUID
     */
    private String resolveTraceId(String incomingTraceId) {
        // 保留合规的上游编号，便于跨服务传递同一条调用链的关联信息。
        if (incomingTraceId != null && SAFE_TRACE_ID.matcher(incomingTraceId).matches()) {
            return incomingTraceId;
        }
        // UUID 符合上面的字符规则，且在实际请求量下具有足够低的碰撞概率。
        return UUID.randomUUID().toString();
    }
}
