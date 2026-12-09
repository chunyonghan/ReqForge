---
name: hitl-checkpointer
description: "设计 ReqForge 人工审核中断、Checkpointer 持久化恢复和幂等导出。Use when 用户提到模块 6、HITL、Graph interrupt、RedisSaver、PostgreSqlSaver、恢复或幂等导出。"
---

### 5.9 模块 6 提示词：HITL + 持久化 Checkpointer

```
【模块 6：HITL + 持久化 Checkpointer｜简历重点】

目标：让系统在"人工确认需求基线"节点可暂停、可持久化、可恢复、导出幂等。必须先完成模块 T 的技术验证。

请按以下顺序产出：

1. Graph 中断接入（基于模块 T 验证通过的 API）：
   - 在 reviewer 之后、export 之前插入 human_review 节点
   - 用 Graph 层 interrupt（不是 HumanInTheLoopHook，后者是工具审批语义）
   - 中断时状态通过 Checkpointer 持久化（RedisSaver 或 PostgreSqlSaver，用模块 T 验证通过的那个）
   - 人工提交 approve/edit/reject 后 resume
   - 说明 threadId、runId、taskId 三者的关系

2. 幂等导出：
   - 导出动作：生成 SRS 文档（Word 或 Markdown）、导出 PlantUML/Mermaid SVG/PNG
   - 幂等键 = runId + artifactVersion，export_record 表唯一约束
   - 恢复后重复导出，断言不产生重复文件
   - 说明：为什么不能仅凭 threadId 假定导出不重复

3. 人工审核 API 与前端对接：
   - POST /api/v1/tasks/{taskId}/review，body: {decision, comment}
   - GET /api/v1/tasks/{taskId}/status，返回当前中断点
   - 前端审核页对接这三个接口

4. 恢复验证测试：
   - 集成测试：跑到中断 → 模拟重启（新 Graph 实例）→ 同一 threadId resume → 断言状态完整
   - 重复 resume + export，断言幂等
   - 用 Testcontainers 起 Redis/PostgreSQL

5. 异常兜底：
   - Checkpointer 不可用 → 降级为经验证可用的内存型 Checkpointer + 告警；人工审核仍可进行但重启丢失。`MemorySaver` 是否存在及其 API 须先按模块 4 的要求核实。
   - resume 时状态合并异常 → 捕获并记录，返回明确错误码，不静默失败

产出要求：
- 先说明"模块 T 验证结论如何影响这里的设计"，我确认后再写代码。
- 如果模块 T 验证不通过，这里要给出替代方案（手写状态机或升级预发布版）。
- 幂等性要有测试证明，不能只写设计。

对应笔记章节：第 14 章（会话状态）、第 29 章（HITL/Checkpointer）、第 8 章（异常恢复）。
笔记外新知识：Graph interrupt 与 HumanInTheLoopHook 的区别、threadId/runId/幂等键、RedisSaver 配置。
```

---
