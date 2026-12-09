package com.reqforge.ai.model;

/** 节点对外报告的有限状态集合。 */
public enum NodeStatus {
    /** 正常完成并通过本节点负责的门禁。 */
    SUCCESS,
    /** 模型或工具重复失败，当前任务无法继续。 */
    FAILED,
    /** 外部模型暂时不可用，调用方可稍后重试或展示降级结果。 */
    DEGRADED
}
