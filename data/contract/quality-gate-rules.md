# 确定性质量门禁规则

## 1. 目的与边界

本文件定义对结构化需求结果和模型图代码执行的确定性检查。门禁只判断可重复、可由程序明确判定的格式、必填值、标识符和语法问题；不判断需求是否理解正确。需求遗漏、语义偏移、无依据补充及关系是否符合业务含义，交由 Reviewer Lite 检查。

门禁输入至少包括：结构化需求 JSON、原始需求文本、PlantUML 用例图代码、Mermaid 业务流程图代码。原始需求文本用于核对 `sourceQuote`；模型图代码作为单独输入校验。任何检查无法执行时不得静默跳过，应返回明确的门禁问题。

## 2. 统一失败结果

确定性门禁返回统一结果对象：

```json
{
  "passed": false,
  "issues": [
    {
      "ruleId": "REQUIREMENT_ID_DUPLICATE",
      "severity": "ERROR",
      "path": "$.functionalRequirements[1].requirementId",
      "message": "requirementId 与另一条需求重复。",
      "expected": "在本次结果中唯一的非空标识符",
      "actual": "FR-001"
    }
  ]
}
```

- `passed`：全部阻断性检查通过时为 `true`；存在任一 `ERROR` 时为 `false`。
- `issues`：检查问题列表；通过时返回空数组。
- `ruleId`：稳定的规则编号，供日志、测试和统计使用。
- `severity`：本文件当前使用 `ERROR`；错误阻止工作流进入下一节点。
- `path`：JSONPath 或图类型与节点路径，用于定位问题；无法定位具体字段时使用规则约定的输入路径。
- `message`：简明说明失败原因。
- `expected` / `actual`：能明确说明时填写；不适用时使用 `null`。

## 3. 确定性检查

| 规则编号 | 检查什么 | 通过条件 | 失败时返回 |
| --- | --- | --- | --- |
| `SCHEMA_INVALID` | 使用 `data/contract/requirement-schema.json` 校验 JSON 的类型、必填字段、枚举、数组元素及禁止的额外字段。 | 整份 JSON 符合 Schema。 | `path` 指向首个或具体失败字段；`message` 说明类型、必填或枚举错误；`expected` 和 `actual` 尽可能给出值或类型。 |
| `REQUIRED_VALUE_BLANK` | 检查 Schema 中必填字符串去除首尾空白后是否仍有内容。覆盖 `requirementId`、标题、描述、`sourceQuote`、状态、规则/异常/参与者 ID、验收字段等字符串。 | 所有必填字符串均非空白。字面值“待确认”是有效内容。 | `ruleId=REQUIRED_VALUE_BLANK`；`path` 指向空白字段；`expected="非空字符串"`；`actual` 返回实际值或空值标识。 |
| `REQUIREMENT_ID_DUPLICATE` | 检查 `functionalRequirements` 与 `nonFunctionalRequirements` 合并后的 `requirementId` 是否重复。 | 所有需求 ID 在本次分析结果内唯一。 | `path` 指向重复 ID 的后续出现位置；`expected="唯一 requirementId"`；`actual` 为重复 ID。 |
| `ENTITY_ID_DUPLICATE` | 分别检查参与者 `actorId`、规则 `ruleId`、异常 `exceptionId`、验收条件 `criterionId`、问题 `questionId`、假设 `assumptionId` 在各自集合内唯一。不同类型之间不要求使用同一编号空间。 | 每类实体内部无重复 ID。 | `ruleId=ENTITY_ID_DUPLICATE`；`path` 指向重复 ID；`expected="该实体集合内唯一"`；`actual` 为重复 ID。 |
| `REQUIREMENT_REFERENCE_INVALID` | 检查 `acceptanceCriteria[].requirementId`、`traceability[].requirementId` 及参与者、业务规则、异常的 `relatedRequirementIds` 是否指向 `functionalRequirements` 中存在的 ID。 | 每个被引用的 ID 都存在于功能需求集合。关系数组允许为空。 | `ruleId=REQUIREMENT_REFERENCE_INVALID`；`path` 指向无效引用；`expected="存在的功能需求 ID"`；`actual` 为未找到的 ID。 |
| `RELATED_REQUIREMENT_REFERENCE_INVALID` | 如待确认问题或假设提供了 `relatedRequirementIds`，检查其 ID 是否存在于功能需求或非功能需求集合。 | 所有已填写引用均有效；未填写关联列表不构成失败。 | `ruleId=RELATED_REQUIREMENT_REFERENCE_INVALID`；`path` 指向无效引用；`expected="存在的需求 ID"`；`actual` 为未找到的 ID。 |
| `SOURCE_QUOTE_NOT_FOUND` | 将参与者、功能/非功能需求、业务规则、异常和追踪关系中的 `sourceQuote` 与原始需求文本进行字面子串比对。此项只确认文本存在，不确认语义支持关系。 | 引用文本是原文的非空连续片段。 | `ruleId=SOURCE_QUOTE_NOT_FOUND`；`path` 指向引用字段；`expected="原文中的连续片段"`；`actual` 为未匹配的引用文本。 |
| `SOURCE_TEXT_MISSING` | 检查门禁执行时是否提供原始需求文本，以便验证引用。 | 原始需求文本存在且可读取。 | `ruleId=SOURCE_TEXT_MISSING`；`path="$.sourceText"`；`message` 说明无法核验引用；`expected="原始需求文本"`；`actual=null`。 |
| `PLANTUML_SYNTAX_INVALID` | 对 PlantUML 用例图代码执行语法检查。检查器运行失败或超时时也视为未通过，不能误报为语法通过。 | 检查器正常结束且报告语法有效。 | `ruleId=PLANTUML_SYNTAX_INVALID`；`path` 指向图代码；`message` 摘要错误行或检查器异常/超时；`expected="语法检查通过"`；`actual` 为诊断摘要。 |
| `MERMAID_PRECHECK_INVALID` | 使用 Mermaid 解析能力对流程图代码做语法预检。此项不检查业务流程是否正确。 | 解析器正常完成且无语法错误。 | `ruleId=MERMAID_PRECHECK_INVALID`；`path` 指向图代码；`message` 摘要解析错误或解析器异常；`expected="语法解析通过"`；`actual` 为诊断摘要。 |

### 3.1 检查说明

- Schema 的 `minLength` 不会排除只含空格的字符串，因此需要 `REQUIRED_VALUE_BLANK` 补充检查。
- JSON Schema 可检查字段结构和 `qualityAttribute` 枚举值；跨数组 ID 引用需要门禁代码额外校验。
- `sourceQuote` 命中原文只代表“这段文字确实出现过”，不代表它足以支持对应需求或规则；支持关系由 Reviewer 判断。
- 关系数组中的空数组允许保留“无法可靠关联”的情况；不允许为了通过检查而猜测 ID。
- PlantUML / Mermaid 检查器及其 API、版本和超时配置须在实现时核实；检查器不可用时应返回错误，不得假装通过。

## 4. Reviewer Lite 语义检查（不属于确定性门禁）

以下内容需要结合原始需求理解，不应伪装成确定性规则。Reviewer Lite 对每个问题输出 `issueType`、`severity`、`targetNode`（`extractor` 或 `writer`）和 `description`。

| 问题类型 | 检查什么 | 发现问题时的输出 |
| --- | --- | --- |
| `OMISSION` | 原文中的关键参与者、业务动作、规则、异常或约束是否在结构化需求/SRS 中遗漏。 | `ReviewIssue`，指出遗漏内容及建议修订目标节点。 |
| `SEMANTIC_DRIFT` | 结构化需求、SRS 或图是否改变了原文含义、范围、条件或责任主体。 | `ReviewIssue`，描述原文意图与产出之间的偏差。 |
| `UNSUPPORTED_ADDITION` | 是否出现原文没有依据、又被写成已确认事实的需求、规则、数值或验收结果。 | `ReviewIssue`，指出无依据内容；要求标为建议/待确认或删除。 |
| `STATUS_MISCLASSIFIED` | `CONFIRMED`、`PENDING`、`SUGGESTED` 是否符合原文明确程度；模型推断是否被误当成用户确认。 | `ReviewIssue`，指出状态与证据不一致之处。 |
| `RELATION_SEMANTIC_ERROR` | 参与者、业务规则或异常关联到的需求 ID 虽然存在，但业务关系是否真实成立。 | `ReviewIssue`，说明不成立或缺乏依据的关联。 |
| `QUALITY_ATTRIBUTE_MISCLASSIFIED` | 非功能需求的 `qualityAttribute` 分类是否符合原文含义；程序只检查枚举合法，不能判定类别语义正确。 | `ReviewIssue`，指出分类不当或应使用 `UNCLASSIFIED` 的情况。 |
| `ACCEPTANCE_CRITERION_UNSUPPORTED` | `verificationMethod`、`expectedResult` 是否有原文依据或清楚标为“待确认”；是否引入未经确认的阈值。 | `ReviewIssue`，指出无依据的验收方法/结果，并建议标待确认或修改。 |

Reviewer 的语义问题应通过 Graph 路由返回相关生成节点修订；门禁不得把语义判断改写成简单关键词匹配。Reviewer 问题按统一 `ReviewIssue` 结构返回，不混入上述确定性门禁的 `issues`。

## 5. 门禁与语义问题的处理顺序

1. 先执行 Schema、必填值、唯一 ID、引用和原文引用检查。
2. JSON 结构及引用检查通过后，再运行 PlantUML 与 Mermaid 语法检查。
3. 任一确定性检查返回 `ERROR`，停止向后流转，并将 `issues` 作为对应生成节点的修复反馈。
4. 确定性检查全部通过后，由 Reviewer Lite 检查遗漏、偏移、无依据补充及关联语义。
5. 图语法通过不能替代图的业务语义审查；原文引用命中也不能替代需求正确性判断。

## 6. 规则边界与待验证项

- 本文件定义的是检查契约，不是代码实现；实际使用的 JSON Schema 校验器、PlantUML 检查方式和 Mermaid 解析 API 需在对应模块开工前核实。
- 确定性门禁可以证明“格式符合、引用 ID 存在、图语法可解析”等有限结论，不能证明需求完整、业务关系正确或方案满足真实业务。
- 若检查器不可用、超时或发生异常，必须以明确失败问题返回，禁止将“未检查”记录为“已通过”。