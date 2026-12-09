# 软件需求规格说明书（SRS）模板

> 本模板用于把结构化需求分析结果整理为可审查的 SRS。方括号中的内容是待填变量；没有来源或尚未确认的信息应标为“待确认”，不得补造事实或指标。

## 文档信息

- 文档名称：[documentTitle]
- 版本：[version]
- 日期：[date]
- 状态：[draftStatus]

## 1. 引言

### 1.1 编写目的

[说明本文档要描述什么、供哪些相关人员审查或使用。只填写已有输入支持的信息。]

### 1.2 系统范围

[systemPurpose]

[systemScope]

### 1.3 术语与缩略语

| 术语/缩略语 | 含义 | 来源或备注 |
| --- | --- | --- |
| [term] | [meaning] | [sourceOrNote] |

### 本章输入与输出

- **输入变量**：`documentTitle`、`version`、`date`、`draftStatus`、`systemPurpose`、`systemScope`、`terms`。
- **输出格式**：目的与范围使用简洁段落；术语使用上表；未知项写“待确认”，不凭空补齐。

## 2. 总体描述

### 2.1 产品概述

[productPerspective]

### 2.2 用户类别与特征

| 用户/参与者 | 角色或职责 | 与系统的交互 | 依据 |
| --- | --- | --- | --- |
| [actor.name] | [actor.description] | [interaction] | [actor.sourceQuote] |

### 2.3 运行环境

[operatingEnvironment]

### 2.4 约束与依赖

| 约束或依赖 | 描述 | 来源/状态 |
| --- | --- | --- |
| [constraintOrDependency] | [description] | [sourceOrStatus] |

### 2.5 假设与待确认问题

**假设**（模型推断，尚未视为用户确认的事实）：

| 假设编号 | 假设内容 | 推断依据 | 相关需求 |
| --- | --- | --- | --- |
| [assumption.assumptionId] | [assumption.description] | [assumption.basis] | [assumption.relatedRequirementIds] |

**待确认问题**（需要用户或相关人员澄清）：

| 问题编号 | 问题 | 影响的需求 |
| --- | --- | --- |
| [openQuestion.questionId] | [openQuestion.question] | [openQuestion.relatedRequirementIds] |

### 本章输入与输出

- **输入变量**：`actors`、`assumptions`、`openQuestions`，以及已提供的 `productPerspective`、`operatingEnvironment`、`constraintsAndDependencies`。
- **输出格式**：产品概述使用段落；用户类别、约束、假设和待确认问题使用表格。假设与待确认问题必须分开列示；没有内容时注明“无”或保留空表，不得相互代替。

## 3. 功能需求

按功能需求逐项编写。一个条目尽量只表达一个主要系统行为。

### FR-[requirementId] [title]

- **描述**：[description]
- **状态**：[requirementStatus：CONFIRMED / PENDING / SUGGESTED]
- **原文依据**：[sourceQuote]
- **相关参与者**：[relatedActors]
- **相关业务规则**：[relatedBusinessRules]
- **相关异常场景**：[relatedExceptions]
- **验收条件**：[acceptanceCriteria]
- **追踪关系**：[traceability]

（按需重复上述条目。）

### 本章输入与输出

- **输入变量**：`functionalRequirements`、`actors`、`businessRules`、`exceptions`、`acceptanceCriteria`、`traceability`。
- **输出格式**：按 `requirementId` 分节，使用上述字段清单；保留需求状态和原文依据。未确认内容不得改写成已确认要求。

## 4. 非功能需求

仅记录输入中明确提出或经确认的质量属性与约束。缺少可验证目标时，标为“待确认”，不要自行添加数值门槛。

| 编号 | 类别 | 需求描述 | 可验证条件/目标 | 原文依据 | 状态 |
| --- | --- | --- | --- | --- | --- |
| [requirementId] | [qualityAttribute] | [description] | [verificationConditionOrPending] | [sourceQuote] | [requirementStatus] |

### 本章输入与输出

- **输入变量**：`nonFunctionalRequirements` 中的需求编号、标题、描述、原文依据和状态；必要时使用已确认的验证条件。
- **输出格式**：使用上表逐项列出。性能、安全、可用性、易用性等类别仅在输入有依据时填写；没有依据的目标标“待确认”。

## 5. 验收标准

### 5.1 验收条件清单

| 条件编号 | 关联需求编号 | 验收条件 | 检查方式 | 预期结果 |
| --- | --- | --- | --- | --- |
| [criterionId] | [requirementId] | [description] | [verificationMethod] | [expectedResult] |

### 5.2 验收约定

- 验收条件应可观察、可判定，并关联到对应的功能需求。
- 尚无足够信息形成可验证条件时，标注“待确认”，不要自行推定业务规则或阈值。
- 原文没有给出验收条件时，可提出待审查的候选条件，但不得写成已经确认。

### 本章输入与输出

- **输入变量**：`acceptanceCriteria`、关联的 `functionalRequirements`，以及经确认的 `verificationMethod` 和 `expectedResult`。
- **输出格式**：按上表列出验收条件，并通过 `requirementId` 关联需求；缺少的检查方式或预期结果明确标“待确认”。

---

## 编写约束

1. 需求描述应忠实于输入；不得把假设或建议写成用户已确认的事实。
2. 保留需求编号、状态和原文依据，便于从 SRS 回溯到结构化分析结果。
3. 如果输入变量缺失、含义不明或彼此矛盾，标注“待确认”并指出缺口，不擅自补全。