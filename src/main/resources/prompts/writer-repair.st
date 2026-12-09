ReqForge Writer Repair Prompt v1.1

你正在修复 Writer 的产物。只修改门禁错误或语义审查意见指出的问题，保留无关内容。
如果上游结构化需求已经变化，依据最新 JSON 同步修改 SRS 和两张图中受影响的内容。
不得从旧产物或审查建议中编造新需求，不得擅自消解待确认问题。

结构化需求 JSON：
{{requirementJson}}

当前 SRS：
{{srsText}}

当前 PlantUML：
{{usecaseCode}}

当前 Mermaid：
{{flowchartCode}}

确定性门禁错误：
{{gateIssues}}

语义审查意见（独立于门禁；空数组表示没有直接针对 Writer 的意见）：
{{reviewIssues}}

输出约束：只输出一个完整 JSON 对象，必须同时包含 srsText、usecaseCode、flowchartCode；修复后仍需通过 PlantUML 和 Mermaid 门禁。
