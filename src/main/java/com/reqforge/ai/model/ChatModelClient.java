package com.reqforge.ai.model;

import java.util.List;

/**
 * 模型网关接口，节点只依赖这个接口，不绑定某一家模型 SDK。
 *
 * <p>解决问题：DeepSeek、通义千问或其他 OpenAI 兼容服务可以替换，而不改 Extractor/Writer。
 * 不这么做会怎样：节点直接依赖 SDK，论文基线和后续企业部署会被供应商锁定。
 * 如何验证：节点测试注入 FakeChatModelClient，不需要 API Key 也能重复运行。
 * 大白话：这是模型的“插座”，换哪家模型只换插头后面的适配器。</p>
 *
 * <p>学习映射：课程第 6/7 章模型接入与配置隔离；笔记外知识：端口适配器（Port/Adapter）边界。</p>
 */
@FunctionalInterface
public interface ChatModelClient {

    /**
     * 调用一次聊天模型。
     *
     * @param nodeName 固定节点名，用于日志和低基数指标
     * @param messages system/user 消息
     * @param jsonMode 是否要求模型返回 JSON 对象
     * @return 模型正文和 Token 用量
     */
    ModelCompletion complete(String nodeName, List<ModelMessage> messages, boolean jsonMode);
}
