package com.reqforge.common.error;

import java.util.Objects;

/**
 * 表示可预期的业务错误，并携带项目错误码。
 *
 * <p>业务代码遇到已知规则冲突时抛出此异常，由 {@link GlobalExceptionHandler}
 * 转成统一 HTTP 错误响应。它与编程缺陷或基础设施故障区分开，避免业务代码重复拼装响应。</p>
 */
public class BusinessException extends RuntimeException {

    /** 异常对应的稳定错误码，供全局异常处理器生成统一响应。 */
    private final ErrorCode errorCode;

    /**
     * 使用错误码内置的默认说明创建业务异常。
     *
     * @param errorCode 异常对应的项目错误码
     */
    public BusinessException(ErrorCode errorCode) {
        this(errorCode, errorCode.getMessage());
    }

    /**
     * 使用自定义、面向调用方的说明创建业务异常。
     *
     * @param errorCode 异常对应的项目错误码
     * @param message 可安全返回给调用方的业务说明
     */
    public BusinessException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = Objects.requireNonNull(errorCode, "errorCode must not be null");
    }

    /** @return 此业务异常对应的错误码及默认 HTTP 状态 */
    public ErrorCode getErrorCode() {
        return errorCode;
    }
}
