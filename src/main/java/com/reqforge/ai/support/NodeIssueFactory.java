package com.reqforge.ai.support;

import com.reqforge.ai.model.ModelClientException;
import com.reqforge.service.gate.GateIssue;

/** 节点把模型协议故障转换为可读的修复上下文；这类问题不冒充业务语义审查。 */
public final class NodeIssueFactory {
    private NodeIssueFactory() {
    }

    public static GateIssue outputInvalid(String path, Exception ex) {
        return new GateIssue("MODEL_OUTPUT_INVALID", GateIssue.Severity.ERROR, path,
                "模型输出不符合节点约定的 JSON 结构。", "可解析的 JSON 对象和必需字段",
                ex.getMessage(), "只修复输出格式，不新增原文没有的需求内容。");
    }

    public static GateIssue modelUnavailable(String path, ModelClientException ex) {
        return new GateIssue("MODEL_CALL_FAILED", GateIssue.Severity.ERROR, path,
                "模型调用在有限重试后仍未完成。", "可用的模型响应",
                "status=" + ex.statusCode(), "检查 API Key、端点、限流和网络后重新运行。");
    }
}
