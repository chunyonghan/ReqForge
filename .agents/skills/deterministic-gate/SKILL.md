---
name: deterministic-gate
description: "构造 ReqForge 确定性质量门禁、测试夹具和 GateIssue 输出。Use when 用户提到 QualityGateService、PlantUML 语法校验、Mermaid 预检、JSON Schema 校验或门禁测试夹具。"
---

### 5.5 模块 2 提示词：确定性质量门禁

```
【模块 2：确定性质量门禁｜先写测试夹具，再写门禁】

目标：把"程序能准确判断的事情"做出来。不调用大模型。这是简历防御力最强的部分。

请按以下顺序产出：

1. 测试夹具（先写这个，再写实现）：
   `src/test/resources/fixtures/` 下准备：
   - valid-requirement.json（完整合法）
   - missing-field.json（缺必填字段）
   - duplicate-id.json（requirementId 重复）
   - dangling-traceability.json（traceability 引用了不存在的 requirementId）
   - valid-usecase.puml（合法 PlantUML 用例图）
   - invalid-usecase.puml（语法错误）
   - valid-flow.mmd（合法 Mermaid 流程图）
   - invalid-flow.mmd（语法错误）
   每份夹具配一个"预期门禁结果"的注释或伴随的 .expected.json。

2. `QualityGateService` 接口与实现：
   输入：(rawRequirement, requirementJson, usecaseCode, flowchartCode)
   输出：List<GateIssue>，GateIssue 含 ruleName、severity、fieldPath、message、suggestion。
   检查项：
   - JSON Schema 校验（networknt/json-schema-validator）
   - requirementId 唯一性
   - traceability 引用有效性
   - 必填字段非空
   - PlantUML 语法：通过 `java -jar plantuml.jar -syntax` 子进程，标准输入传源码，读标准输出判断是否含 ERROR。注意：正确写法是 `-syntax` 不带参数，不是 `-syntax USECASE`。子进程要设超时（建议 5s）。
   - Mermaid 预检：MVP 用正则做首行类型关键字 + 基础结构检查；标注"这不是完整语法校验，完整校验在模块 5 可选接入 Node 服务"。

3. JUnit 5 测试：
   用步骤 1 的夹具，逐项断言 GateIssue 的 ruleName 和 fieldPath 正确。
   覆盖率要求：每个检查项至少 2 个正例、2 个反例。

4. 一个 `GateIssueFormatter`，把 GateIssue 列表格式化成"给 LLM 看的错误上下文"（用于模块 4 的修复 Prompt）。

产出要求：
- 先产出测试夹具和预期结果，等我确认后再写实现。
- PlantUML 子进程校验要有超时和异常兜底（子进程挂了不能拖垮主流程）。
- 明确写出"哪些检查是确定性的，哪些不做"（语义检查不做，留给 Reviewer）。

对应笔记章节：第 24 章（Tool 参数校验）、第 26 章（统一异常返回）。
笔记外新知识：PlantUML -syntax 正确用法、Mermaid parse() 异步特性、networknt 库用法。
```

---
