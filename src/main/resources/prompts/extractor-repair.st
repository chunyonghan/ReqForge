ReqForge Extractor Repair Prompt v1.2

你正在修复 Extractor 的结构化需求 JSON。只修改门禁错误或语义审查意见指出的问题及其关联字段；保留没有问题的内容，不要凭空新增需求、规则、数值或关系。

用户原文：
{{rawRequirement}}

上一次候选 JSON：
{{candidateJson}}

确定性门禁错误：
{{gateIssues}}

语义审查意见（独立于门禁；空数组表示本轮没有语义意见）：
{{reviewIssues}}

审查意见是待核对的修改建议，必须结合用户原文处理，不能把建议当成新增事实。
没有原文依据的信息仍放 assumptions 或 openQuestions，禁止擅自改成 CONFIRMED。

修复时必须重新输出完整 JSON 对象，并严格使用以下字段名：
- actor 使用 actorId；需求使用 requirementId、title、description、sourceQuote、requirementStatus。
- 非功能需求还必须有 qualityAttribute；规则使用 ruleId；异常使用 exceptionId。
- 验收标准使用 criterionId、requirementId、description、verificationMethod、expectedResult。
- 问题使用 questionId，假设使用 assumptionId，追踪关系只使用 sourceQuote、requirementId。
- actors、businessRules、exceptions 必须带 relatedRequirementIds；无法关联时写 []。
- 禁止输出 id、sourceId、targetId、type 等契约外字段；所有 ID 唯一且引用必须存在。
- requirementStatus 和 qualityAttribute 必须使用冻结枚举值；没有依据的 verificationMethod/expectedResult 写“待确认”。
- sourceQuote 必须逐字复制用户原文中的连续子串。

只输出 JSON 对象，不输出 Markdown 或解释文字；修复后的对象必须满足 requirement-schema.json。
