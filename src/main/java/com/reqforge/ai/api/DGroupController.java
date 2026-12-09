package com.reqforge.ai.api;

import com.reqforge.ai.evaluation.SingleAgentBaselineNode;
import com.reqforge.ai.evaluation.SingleAgentBaselineResult;
import com.reqforge.common.api.Result;
import jakarta.validation.Valid;
import org.slf4j.MDC;
import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * D 组单 Agent 基线的验证入口，仅在 evaluation profile 下注册。
 *
 * <p>解决问题：评测脚本和人工都需要一个稳定入口调用 D 组。不这么做会怎样：只能
 * 从测试代码触发基线，难以观察真实模型的直出解析失败和 Token 成本。如何验证：启动
 * 应用后 POST /api/v1/evaluation/d-group，响应中的 parseFailed、usage 和四个产物可直接审查。
 * 大白话：这是单 Agent 基线的“单独答题按钮”。</p>
 *
 * <p>学习映射：课程第 31 章分层接口、第 8 章配置隔离；接入层只负责请求校验和调用，
 * 实验入口按需开启，不把评测规则塞进业务 API。</p>
 */
@RestController
@Profile("evaluation")
@RequestMapping(path = "/api/v1/evaluation", produces = MediaType.APPLICATION_JSON_VALUE)
public class DGroupController {

    private final SingleAgentBaselineNode baselineNode;

    public DGroupController(SingleAgentBaselineNode baselineNode) {
        this.baselineNode = baselineNode;
    }

    /** 单次调用 D 组；不会执行门禁、Reviewer 或修复。 */
    @PostMapping(path = "/d-group", consumes = MediaType.APPLICATION_JSON_VALUE)
    public Result<SingleAgentBaselineResult> run(@Valid @RequestBody DGroupRequest request) {
        return Result.success(baselineNode.execute(request.rawRequirement()), MDC.get("traceId"));
    }
}
