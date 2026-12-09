package com.reqforge.common.error;

import org.springframework.http.HttpStatus;

/**
 * 项目统一错误码目录。
 *
 * <p>错误码按五位数区段归属到发生问题的层次，方便日志统计、接口排查和后续扩展：
 * 1xxxx 为接入层，2xxxx 为需求业务域，3xxxx 为模型侧，4xxxx 为工具或质量门禁，
 * 5xxxx 为持久化。HTTP 状态码描述 HTTP 层结果，错误码则提供项目内部稳定的细分语义，
 * 两者一起返回给客户端。</p>
 */
public enum ErrorCode {
    /** 未预期的服务端错误；响应不回传内部异常消息。 */
    INTERNAL_ERROR("10000", "Internal server error", HttpStatus.INTERNAL_SERVER_ERROR),
    /** 请求参数、格式或字段校验失败。 */
    INVALID_REQUEST("10001", "Invalid request", HttpStatus.BAD_REQUEST),
    /** 需求业务规则不允许当前操作。 */
    BUSINESS_ERROR("20001", "Business rule violation", HttpStatus.UNPROCESSABLE_ENTITY),
    /** 后续模型服务调用失败时使用；本阶段尚未实现模型调用。 */
    MODEL_ERROR("30001", "Model service error", HttpStatus.BAD_GATEWAY),
    /** 后续确定性门禁拒绝产物时使用；本阶段尚未实现门禁逻辑。 */
    GATE_ERROR("40001", "Quality gate rejected the result", HttpStatus.UNPROCESSABLE_ENTITY),
    /** 后续持久化读写失败时使用；本阶段尚未接入数据库。 */
    PERSISTENCE_ERROR("50001", "Persistence error", HttpStatus.INTERNAL_SERVER_ERROR);

    /** 对外稳定返回的错误码字符串。 */
    private final String code;
    /** 默认、通用的安全错误说明；特定业务可在安全范围内提供更具体说明。 */
    private final String message;
    /** 该错误对应的 HTTP 状态码。 */
    private final HttpStatus httpStatus;

    /**
     * 保存一项错误码的接口表现。
     *
     * @param code 对外稳定返回的错误码
     * @param message 默认错误说明
     * @param httpStatus 对应的 HTTP 状态码
     */
    ErrorCode(String code, String message, HttpStatus httpStatus) {
        this.code = code;
        this.message = message;
        this.httpStatus = httpStatus;
    }

    /** @return 对外使用的错误码字符串 */
    public String getCode() {
        return code;
    }

    /** @return 默认错误说明 */
    public String getMessage() {
        return message;
    }

    /** @return 对应的 HTTP 状态码 */
    public HttpStatus getHttpStatus() {
        return httpStatus;
    }
}
