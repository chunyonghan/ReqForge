package com.reqforge.ai.model;

import java.util.List;

/**
 * 可选的 Tool Calling 能力。
 *
 * <p>单独定义子接口是为了保持 {@link ChatModelClient} 的最小兼容边界：Extractor
 * 和 Writer 只需要普通对话，Reviewer 发现客户端支持此接口时才启用工具。</p>
 */
public interface ToolCallingModelClient extends ChatModelClient {

    /** 使用工具定义发起一次模型请求。 */
    ModelCompletion completeWithTools(String nodeName, List<ModelMessage> messages,
                                      boolean jsonMode, List<ModelToolDefinition> tools);
}
