---
name: graph-orchestration
description: "设计 ReqForge Extractor、Writer、Reviewer Lite 的多节点流程、三路有界修复和工具调用。Use when 用户提到 StateGraph、Graph 编排、三路修复、Reviewer Lite 或 Tool Calling。"
---

执行顺序：以下保留模块 3 与模块 4 的原始 SOP。模块 3 明确先用顺序调用跑通 Extractor → Writer；完成后模块 4 再引入 Graph 编排。不要把两个阶段合并。

### 5.6 模块 3 提示词：Extractor + Writer

```
【模块 3：Extractor + Writer｜含 Extractor 独立修复】

目标：让系统真正"从需求文本生成结构化需求和 SRS + 图"。这是业务主干。

请按以下顺序产出：

1. Prompt 模板（外部化到 resources/prompts/）：
   - extractor-system.st：Extractor 的系统提示，强调"不确定的信息放 openQuestions，推断的放 assumptions，不要编造 CONFIRMED"
   - extractor-repair.st：Extractor 修复提示，接收 Schema 错误列表
   - writer-srs.st：生成 SRS 章节
   - writer-usecase.st：生成 PlantUML 用例图
   - writer-flowchart.st：生成 Mermaid 流程图
   - writer-repair.st：Writer 修复提示，接收语法错误列表
   每个模板给出变量占位符说明。

2. Extractor 节点：
   - 输入：rawRequirement
   - 输出：requirementJson（映射到 Java Record，不用 Map）
   - 输出后立即过 JSON Schema 校验
   - 不合格 → 调 extractor-repair 模板，带 Schema 错误，最多 2 轮；仍不合格 → 返回 FAILED 状态 + 未通过项
   - 打点：recordNodeCall、recordTokenUsage、recordGateFailure

3. Writer 节点（两个子步骤）：
   - 输入：requirementJson
   - 输出：srsText、usecaseCode、flowchartCode
   - 生成后调 QualityGateService 的图语法部分
   - 不合格 → 调 writer-repair 模板，带语法错误，最多 2 轮
   - 打点同上

4. 超时与降级：
   - 每个节点单次调用超时配置化（建议 30s）
   - 模型 429/超时 → 指数退避重试 2 次 → 仍失败 → 返回 DEGRADED 状态
   - 用 Resilience4j 或手写重试，说明选择理由

5. 单元测试：
   - Mock 模型调用（Mockito），用 5 条固定需求文本测试 Extractor 的输出结构
   - WireMock 模拟模型 HTTP 响应，测超时和 429 降级

产出要求：
- 先产出 Prompt 模板，我确认措辞后再写节点代码。
- 节点代码先不接 Graph，用顺序调用跑通 Extractor → Writer。
- 每个节点给出"如何用 Postman 或 curl 单独验证"的说明。

对应笔记章节：第 6/13 章（结构化输出）、第 10 章（Prompt 模板）、第 12 章（Prompt 版本化）、第 8 章（超时降级）。
笔记外新知识：openQuestions 与 assumptions 的分离策略、不同图表类型的 Prompt 差异。
```

---

### 5.7 模块 4 提示词：Reviewer Lite + 三路修复 + 真实 Tool Calling

```
【模块 4：Reviewer Lite + 三路修复 + 真实 Tool Calling｜核心必做】

目标：把"生成—门禁—修复"闭环搭起来，并注册真正的 Agent Tool。

请按以下顺序产出：

1. Graph 编排骨架（先用内存型 Checkpointer 跑通逻辑，持久化留到模块 6）：
   - 待验证：先核实当前 Spring AI Alibaba 版本是否提供预期的 `MemorySaver` 类及对应 API；若没有，选择该版本官方支持的内存 Checkpointer 或写最小适配实现，不要按未经确认的类名写代码。
   - 节点：extractor → schema_gate → writer → diagram_gate → reviewer → human_review（模块 6 接）
   - 条件边：
     - schema_gate 失败 → 回 extractor（带 Schema 错误）
     - diagram_gate 失败 → 回 writer（带语法错误）
     - reviewer 发现问题 → 按问题类型回 extractor 或 writer
   - 全局预算：单节点超时 30s、单路修复最多 3 轮、单任务最多模型调用 15 次、单任务 Token 预算配置化、连续 2 轮修复无改善则提前终止

2. Reviewer Lite Agent：
   - 固定检查清单，不做程序能判断的事：
     * 业务规则是否无依据补充（原文没有但被写成 CONFIRMED 的规则）
     * 关键业务动作是否遗漏（用 requirementJson 的 traceability 与原文对照，但这是语义判断，不是 contains）
     * openQuestions 是否被错误消解（原文本该待确认的，被写成已确认）
   - 输出：List<ReviewIssue>，含 issueType、severity、targetNode（extractor 或 writer）、description
   - 打点：recordNodeCall

3. 真实 Tool Calling（至少 1 个）：
   - `search_requirement_standards`：输入 query，返回规范条目列表。MVP 阶段先用内存 Map 或简单 JSON 文件模拟，模块 5 接 RAG 后替换内部实现。
   - 用 Spring AI 的 @Tool 注解注册，带参数校验、超时、统一错误返回。
   - 说明：Graph 节点直接调 QualityGateService 是"系统强制执行"，Agent 调 search_requirement_standards 是"自主工具调用"，两者不要重复执行同一件事。

4. 修复 Prompt 的关键约束：
   - 明确写"只修改门禁/Reviewer 指出的问题，不要重写无关内容"
   - 带错误上下文时，区分"门禁错误"和"语义审查意见"两类
   - 每轮修复后重新过门禁，记录"本轮修复是否让问题数减少"

5. 集成测试：
   - 用测试夹具构造"故意有错"的输入，断言三路修复各自触发、各自收敛或干净降级
   - 断言修复轮次不超过 3，Token 预算不超限

产出要求：
- 先产出 Graph 节点定义和条件边设计，我确认后再写具体节点实现。
- Reviewer Lite 的检查清单先给我看，我判断是否覆盖你关心的语义问题。
- 每个修复路由给出"如何构造一个触发它的测试用例"。

对应笔记章节：第 28 章（Reflection）、第 29 章（StateGraph）、第 24/26 章（Tool 治理）、第 22 章（评测意识）。
笔记外新知识：三路修复条件边设计、Reviewer Lite 检查清单、Tool 注册方式。
```

---
