package com.reqforge.common.error;

import com.reqforge.common.api.Result;
import com.reqforge.common.trace.TraceIdFilter;
import jakarta.validation.ConstraintViolationException;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 将控制器和业务代码抛出的异常转换为统一的 HTTP 响应。
 *
 * <p>Spring MVC 会在控制器异常向外传播时调用这里对应的处理方法。已知错误返回稳定的
 * 错误码和合适的 HTTP 状态；未预期异常只把通用说明交给客户端，详细异常写入服务端
 * 日志供排查，防止内部路径、SQL 或其他实现细节泄露。</p>
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    /** 异常日志使用统一日志门面，实际输出格式由应用日志配置决定。 */
    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /**
     * 处理代码主动报告的业务规则错误。
     * 错误码中声明的 HTTP 状态码和调用方可读说明一起放入统一响应。
     *
     * @param exception 携带业务错误码和说明的异常
     * @return 对应 HTTP 状态及标准错误响应
     */
    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<Result<Void>> handleBusinessException(BusinessException exception) {
        ErrorCode errorCode = exception.getErrorCode();
        return error(errorCode, exception.getMessage(), errorCode.getHttpStatus());
    }

    /**
     * 处理请求对象字段上的 Bean Validation 校验失败。
     * 为避免回显用户提交的敏感值，只返回首个失败字段的名称，不返回其原始内容。
     *
     * @param exception Spring MVC 在绑定请求对象并执行校验失败后抛出的异常
     * @return HTTP 400 及统一请求错误响应
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Result<Void>> handleMethodArgumentNotValid(
            MethodArgumentNotValidException exception) {
        FieldError fieldError = exception.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .orElse(null);
        String message = fieldError == null
                ? "Request validation failed"
                : "Invalid field: " + fieldError.getField();
        return error(ErrorCode.INVALID_REQUEST, message, HttpStatus.BAD_REQUEST);
    }

    /**
     * 处理方法参数或路径参数上的约束校验失败。
     * 此处不返回底层约束消息，保持客户端错误格式稳定并减少内部信息泄露。
     *
     * @param exception Jakarta Validation 产生的约束违反异常
     * @return HTTP 400 及统一请求错误响应
     */
    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<Result<Void>> handleConstraintViolation(
            ConstraintViolationException exception) {
        return error(ErrorCode.INVALID_REQUEST, "Request validation failed", HttpStatus.BAD_REQUEST);
    }

    /**
     * 处理无法读取的请求体，例如 JSON 语法错误或字段类型不匹配。
     *
     * @param exception Spring 在反序列化请求体失败时抛出的异常
     * @return HTTP 400 及统一请求格式错误响应
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Result<Void>> handleUnreadableMessage(
            HttpMessageNotReadableException exception) {
        return error(ErrorCode.INVALID_REQUEST, "Request body is invalid", HttpStatus.BAD_REQUEST);
    }

    /**
     * 兜底处理其他未显式分类的异常。
     * 日志包含方法、路径、traceId、异常类型及堆栈用于服务端排查；HTTP 响应不包含
     * 异常原始消息，避免把数据库结构、内部路径或上游返回内容暴露给客户端。
     *
     * @param exception 未分类的服务端异常
     * @param request 当前 HTTP 请求，用于记录方法和路径
     * @return HTTP 500 及通用错误说明
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Result<Void>> handleUnexpectedException(
            Exception exception, HttpServletRequest request) {
        String traceId = currentTraceId();
        log.error("Unhandled request error: method={}, path={}, traceId={}, exceptionType={}",
                request.getMethod(), request.getRequestURI(), traceId,
                exception.getClass().getName(), exception);
        return error(ErrorCode.INTERNAL_ERROR, ErrorCode.INTERNAL_ERROR.getMessage(),
                HttpStatus.INTERNAL_SERVER_ERROR);
    }

    /**
     * 按统一结构创建错误响应，供各异常处理分支复用。
     *
     * @param errorCode 项目内部稳定错误码
     * @param message 可安全展示给调用方的说明
     * @param status HTTP 状态码
     * @return 状态码和响应体一致的 HTTP 响应
     */
    private ResponseEntity<Result<Void>> error(
            ErrorCode errorCode, String message, HttpStatus status) {
        Result<Void> body = Result.failure(errorCode.getCode(), message, currentTraceId());
        return ResponseEntity.status(status).body(body);
    }

    /**
     * 从 TraceIdFilter 写入的 MDC 中读取当前请求编号。
     * 此方法由请求过滤器内的异常处理流程调用；单元测试直接调用处理器时可能为空。
     *
     * @return 当前线程绑定的 traceId；不存在时返回 {@code null}
     */
    private String currentTraceId() {
        return MDC.get(TraceIdFilter.MDC_KEY);
    }
}
