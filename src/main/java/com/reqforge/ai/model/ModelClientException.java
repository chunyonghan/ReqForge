package com.reqforge.ai.model;

/**
 * 模型网关的可分类异常。
 *
 * <p>解决问题：节点需要区分可重试的 429/5xx/超时和不可重试的配置、鉴权、格式错误。
 * 不这么做会怎样：所有异常都重试会浪费 Token，所有异常都不重试又会放大临时网络故障。
 * 如何验证：用 fake client 分别抛出 retryable=true/false，断言调用次数和最终状态。</p>
 */
public class ModelClientException extends RuntimeException {
    private final boolean retryable;
    private final int statusCode;

    public ModelClientException(String message, boolean retryable, int statusCode) {
        super(message);
        this.retryable = retryable;
        this.statusCode = statusCode;
    }

    public ModelClientException(String message, Throwable cause, boolean retryable, int statusCode) {
        super(message, cause);
        this.retryable = retryable;
        this.statusCode = statusCode;
    }

    public boolean retryable() {
        return retryable;
    }

    public int statusCode() {
        return statusCode;
    }
}
