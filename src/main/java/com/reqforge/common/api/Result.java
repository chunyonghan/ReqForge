package com.reqforge.common.api;

/**
 * 所有 HTTP API 共用的响应外壳。
 *
 * <p>无论接口成功还是失败，调用方都可以按 {@code code/message/data/traceId}
 * 这四个字段解析响应。泛型 {@code T} 表示每个接口自己的业务数据类型；失败时
 * {@code data} 为空。对象创建后字段不可变，避免响应内容在返回过程中被意外改写。</p>
 *
 * @param <T> 当前接口成功时返回的数据类型
 */
public final class Result<T> {

    /** 稳定的机器可读结果码；成功目前统一使用 {@code 00000}。 */
    private final String code;
    /** 供调用方或用户阅读的简短结果说明，不应包含堆栈等内部实现细节。 */
    private final String message;
    /** 接口的业务结果；错误响应中为 {@code null}。 */
    private final T data;
    /** 本次请求的追踪编号，用于把客户端反馈与服务端日志关联起来。 */
    private final String traceId;

    /**
     * 私有构造器确保调用方通过语义明确的工厂方法创建响应。
     */
    private Result(String code, String message, T data, String traceId) {
        this.code = code;
        this.message = message;
        this.data = data;
        this.traceId = traceId;
    }

    /**
     * 创建成功响应。
     *
     * @param data 成功返回的业务数据；无业务数据的接口可以传入 {@code null}
     * @param traceId 当前请求的追踪编号
     * @param <T> 业务数据类型
     * @return 结果码为 {@code 00000}、说明为 {@code success} 的响应对象
     */
    public static <T> Result<T> success(T data, String traceId) {
        return new Result<>("00000", "success", data, traceId);
    }

    /**
     * 创建失败响应。错误数据统一为空，避免调用方误把部分结果当成完整成功结果。
     *
     * @param code 项目定义的稳定错误码
     * @param message 可安全返回给调用方的错误说明
     * @param traceId 当前请求的追踪编号
     * @param <T> 响应声明的数据类型；失败时实际数据为空
     * @return 包含错误码、说明和追踪编号的响应对象
     */
    public static <T> Result<T> failure(String code, String message, String traceId) {
        return new Result<>(code, message, null, traceId);
    }

    /** @return 机器可读的结果码 */
    public String getCode() {
        return code;
    }

    /** @return 面向调用方的结果说明 */
    public String getMessage() {
        return message;
    }

    /** @return 成功时的业务数据；失败时为 {@code null} */
    public T getData() {
        return data;
    }

    /** @return 本次请求的追踪编号 */
    public String getTraceId() {
        return traceId;
    }
}
