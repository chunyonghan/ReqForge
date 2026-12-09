package com.reqforge.controller.api;

import com.reqforge.common.api.Result;
import java.util.Map;
import org.slf4j.MDC;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 基础设施联通性探针，启动后用于确认 Web 和 TraceId 链路。
 *
 * <p>解决问题：启动后需要一个无模型依赖的探针确认 Web、TraceId 和异常处理链路。
 * 不这么做会怎样：真实 Agent 调用失败时，难以区分是模型问题、应用没启动还是响应封装有问题。
 * 如何验证：访问 /ok 检查成功响应与 X-Trace-Id；数据库可用性由 Actuator health 检查，
 * 异常转换由 GlobalExceptionHandlerTest 验证，不再保留故意报错的演示端点。
 * 大白话：这是应用的“电源指示灯”。</p>
 *
 * <p>学习映射：课程第 8 章异常治理和配置隔离；第 26 章统一异常返回。</p>
 */
@RestController
@RequestMapping("/api/v1/health")
public class HealthController {

    /** 成功探针，不调用数据库或模型，适合启动后第一步检查。 */
    @GetMapping("/ok")
    public Result<Map<String, String>> ok() {
        return Result.success(Map.of("status", "ReqForge is running"), traceId());
    }

    private static String traceId() {
        return MDC.get("traceId");
    }
}
