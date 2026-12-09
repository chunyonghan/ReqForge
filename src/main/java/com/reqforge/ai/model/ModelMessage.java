package com.reqforge.ai.model;

/**
 * 一条发送给聊天模型的消息。
 *
 * <p>解决问题：把 system/user 消息从业务字符串中分离出来，避免节点直接拼接 HTTP JSON。
 * 不这么做会怎样：不同节点各自拼请求，角色字段、编码和日志脱敏容易不一致。
 * 如何验证：模型客户端单元测试检查请求中同时存在 system 和 user 消息。
 * 大白话：这是给模型看的“对话中的一行话”。</p>
 *
 * <p>学习映射：课程第 10 章 Prompt 模板；笔记外知识：OpenAI 兼容接口的消息协议。</p>
 */
public record ModelMessage(String role, String content) {
    public ModelMessage {
        if (role == null || role.isBlank()) {
            throw new IllegalArgumentException("message role must not be blank");
        }
        if (content == null || content.isBlank()) {
            throw new IllegalArgumentException("message content must not be blank");
        }
    }
}
