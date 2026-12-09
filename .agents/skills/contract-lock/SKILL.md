---
name: contract-lock
description: "锁定 ReqForge 需求契约并产出 JSON Schema、SRS 模板、门禁规则清单和论文大纲。Use when 用户提到模块 0、JSON Schema、requirement-schema.json、SRS 模板或契约锁定。"
---

### 5.2 模块 0 提示词：契约锁定

```
【模块 0：契约锁定】

目标：在写任何生产代码前，冻结所有可能变化的东西。产出是文件，不是代码。

请依次产出以下四份文件，每份产出后等我确认再继续：

如 `data/contract/` 不存在，先创建目录再写文件。

1. `data/contract/requirement-schema.json`
   需求结构化输出的 JSON Schema。字段至少包含：
   - actors（参与者，数组）
   - functionalRequirements（数组，每项含 requirementId、title、description、sourceQuote、requirementStatus）
   - businessRules（数组，含 ruleId、description、sourceQuote）
   - exceptions（异常场景数组）
   - acceptanceCriteria（验收条件数组，关联 requirementId）
   - openQuestions（待确认问题数组）
   - assumptions（模型推断的假设数组，必须与 openQuestions 分开）
   - traceability（sourceQuote → requirementId 的映射数组）
   requirementStatus 枚举：CONFIRMED / PENDING / SUGGESTED。
   说明每个字段为什么需要，特别是 assumptions 和 requirementStatus 的业务意义。

2. `data/contract/srs-template.md`
   SRS 章节模板：引言、总体描述、功能需求、非功能需求、验收标准。
   每个章节标明输入变量和输出格式。

3. `data/contract/quality-gate-rules.md`
   确定性门禁的检查项清单，分两类：
   - 确定性检查：JSON Schema 合规、requirementId 唯一、traceability 引用有效、必填字段非空、PlantUML 语法、Mermaid 预检。
   - 语义检查（不归门禁，归 Reviewer）：遗漏、偏移、无依据补充。
   每项写明"检查什么、失败返回什么结构"。

4. `data/contract/thesis-outline.md`
    论文三级标题大纲。必须覆盖：需求获取与分析、功能/非功能需求、用例模型、业务流程建模、系统架构设计、数据库/接口设计、仿真验证、总结。确保第三章是需求工程语言，不是技术报告。

产出要求：
- 每份文件产出后，用 3–5 句话说明"我作为审查者应该重点看什么"。
- 不要写代码。
- 如果某个字段你不确定是否需要，标"待确认"并给出建议，不要自行决定。

对应笔记章节：第 6/13 章（结构化输出与 DTO）、第 33 章（SDD 接口规范）。
```

---
