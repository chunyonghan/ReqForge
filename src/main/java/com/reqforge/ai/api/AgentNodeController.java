package com.reqforge.ai.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.reqforge.ai.extractor.ExtractorNode;
import com.reqforge.ai.extractor.ExtractorResult;
import com.reqforge.ai.writer.WriterNode;
import com.reqforge.ai.writer.WriterResult;
import com.reqforge.common.api.Result;
import jakarta.validation.Valid;
import org.slf4j.MDC;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 模块 3 的最小手工验证入口。
 *
 * <p>解决问题：没有稳定 HTTP 入口时，用户无法用 Postman 验证“配置 API Key 后节点真的能调用模型”。
 * 不这么做会怎样：只能从单元测试判断，无法观察真实模型响应、Token 用量和门禁修复链路。
 * 如何验证：启动应用后分别 POST /extract 和 /write；响应中的 status、repairRounds、gateResult 可审查。
 * 大白话：这是给两个 Agent 节点开的两个测试按钮。</p>
 *
 * <p>学习映射：课程第 31 章分层架构；接入层只做 DTO 校验和服务调用，不把模型决策写进 Controller。</p>
 */
@RestController
@RequestMapping(path = "/api/v1/agent", produces = MediaType.APPLICATION_JSON_VALUE)
public class AgentNodeController {

    private final ExtractorNode extractorNode;
    private final WriterNode writerNode;

    public AgentNodeController(ExtractorNode extractorNode, WriterNode writerNode) {
        this.extractorNode = extractorNode;
        this.writerNode = writerNode;
    }

    /** 将原始需求交给 Extractor，返回结构化 JSON 和门禁结果。 */
    @PostMapping(path = "/extract", consumes = MediaType.APPLICATION_JSON_VALUE)
    public Result<ExtractorResult> extract(@Valid @RequestBody ExtractRequest request) {
        return Result.success(extractorNode.execute(request.rawRequirement()), traceId());
    }

    /** 将已通过 Extractor 的 requirementJson 交给 Writer，返回 SRS 和两张图。 */
    @PostMapping(path = "/write", consumes = MediaType.APPLICATION_JSON_VALUE)
    public Result<WriterResult> write(@RequestBody JsonNode requirementJson) {
        return Result.success(writerNode.execute(requirementJson), traceId());
    }

    private static String traceId() {
        return MDC.get("traceId");
    }
}
