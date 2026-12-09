package com.reqforge.service.gate;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 跨字段检查：必填字符串、ID 唯一性、引用有效性和原文溯源。
 * 学习映射：第 24 章参数校验；笔记外知识：JSON Schema 之外的跨数组引用约束。
 * ID 按字面比较，不擅自 trim；sourceQuote 也必须与原文逐字一致。
 * 不评价需求遗漏、关联语义或验收标准是否有依据，这些由 Reviewer 处理。
 */
final class RequirementRules {
    List<GateIssue> validate(String rawRequirement, JsonNode root) {
        List<GateIssue> issues = new ArrayList<>();
        validateRequiredValues(root, issues);
        validateUniqueIds(root, issues);
        validateReferences(root, issues);
        validateSourceQuotes(rawRequirement, root, issues);
        return issues;
    }

    private static void validateRequiredValues(JsonNode root, List<GateIssue> issues) {
        if (root == null || !root.isObject()) {
            return;
        }
        checkRequiredFields(root, issues, "actors", "actorId", "name", "description", "sourceQuote");
        checkRequiredFields(root, issues, "functionalRequirements", "requirementId", "title", "description",
                "sourceQuote", "requirementStatus");
        checkRequiredFields(root, issues, "nonFunctionalRequirements", "requirementId", "title", "description",
                "sourceQuote", "requirementStatus", "qualityAttribute");
        checkRequiredFields(root, issues, "businessRules", "ruleId", "description", "sourceQuote");
        checkRequiredFields(root, issues, "exceptions", "exceptionId", "description", "sourceQuote");
        checkRequiredFields(root, issues, "acceptanceCriteria", "criterionId", "requirementId", "description",
                "verificationMethod", "expectedResult");
        checkRequiredFields(root, issues, "openQuestions", "questionId", "question");
        checkRequiredFields(root, issues, "assumptions", "assumptionId", "description", "basis");
        checkRequiredFields(root, issues, "traceability", "sourceQuote", "requirementId");
        checkRelatedArrays(root, issues, "actors");
        checkRelatedArrays(root, issues, "businessRules");
        checkRelatedArrays(root, issues, "exceptions");
        checkRelatedArrays(root, issues, "openQuestions");
        checkRelatedArrays(root, issues, "assumptions");
    }

    private static void checkRequiredFields(JsonNode root, List<GateIssue> issues,
                                            String arrayName, String... fieldNames) {
        JsonNode array = root.get(arrayName);
        if (array == null || !array.isArray()) {
            return;
        }
        for (int i = 0; i < array.size(); i++) {
            JsonNode item = array.get(i);
            for (String fieldName : fieldNames) {
                JsonNode value = item == null ? null : item.get(fieldName);
                if (value != null && value.isTextual() && value.asText().isBlank()) {
                    issues.add(issue("REQUIRED_VALUE_BLANK", path(arrayName, i, fieldName),
                            "必填字符串不能只包含空白。", "非空字符串", value.asText(),
                            "填写真实值；无法确认时使用契约允许的待确认值。"));
                }
            }
        }
    }

    private static void checkRelatedArrays(JsonNode root, List<GateIssue> issues, String arrayName) {
        JsonNode array = root.get(arrayName);
        if (array == null || !array.isArray()) {
            return;
        }
        for (int i = 0; i < array.size(); i++) {
            JsonNode related = array.get(i).get("relatedRequirementIds");
            if (related == null || !related.isArray()) {
                continue;
            }
            for (int j = 0; j < related.size(); j++) {
                JsonNode id = related.get(j);
                if (id != null && id.isTextual() && id.asText().isBlank()) {
                    issues.add(issue("REQUIRED_VALUE_BLANK",
                            path(arrayName, i, "relatedRequirementIds") + "[" + j + "]",
                            "关联需求 ID 不能只包含空白。", "非空字符串", id.asText(),
                            "删除无依据的关联或填写真实需求 ID。"));
                }
            }
        }
    }

    private static void validateUniqueIds(JsonNode root, List<GateIssue> issues) {
        if (root == null || !root.isObject()) {
            return;
        }
        Map<String, String> requirementIds = new HashMap<>();
        checkUnique(root, issues, "functionalRequirements", "requirementId", "REQUIREMENT_ID_DUPLICATE", requirementIds);
        checkUnique(root, issues, "nonFunctionalRequirements", "requirementId", "REQUIREMENT_ID_DUPLICATE", requirementIds);
        checkUnique(root, issues, "actors", "actorId", "ENTITY_ID_DUPLICATE", new HashMap<>());
        checkUnique(root, issues, "businessRules", "ruleId", "ENTITY_ID_DUPLICATE", new HashMap<>());
        checkUnique(root, issues, "exceptions", "exceptionId", "ENTITY_ID_DUPLICATE", new HashMap<>());
        checkUnique(root, issues, "acceptanceCriteria", "criterionId", "ENTITY_ID_DUPLICATE", new HashMap<>());
        checkUnique(root, issues, "openQuestions", "questionId", "ENTITY_ID_DUPLICATE", new HashMap<>());
        checkUnique(root, issues, "assumptions", "assumptionId", "ENTITY_ID_DUPLICATE", new HashMap<>());
    }

    private static void checkUnique(JsonNode root, List<GateIssue> issues, String arrayName, String fieldName,
                                    String ruleId, Map<String, String> seen) {
        JsonNode array = root.get(arrayName);
        if (array == null || !array.isArray()) {
            return;
        }
        for (int i = 0; i < array.size(); i++) {
            JsonNode value = array.get(i).get(fieldName);
            if (value == null || !value.isTextual() || value.asText().isBlank()) {
                continue;
            }
            String id = value.asText();
            String currentPath = path(arrayName, i, fieldName);
            String firstPath = seen.putIfAbsent(id, currentPath);
            if (firstPath != null) {
                issues.add(issue(ruleId, currentPath, "标识符在本次分析结果中重复。",
                        "集合内唯一 ID", id, "生成或修复时保留一个唯一 ID，并同步更新引用。"));
            }
        }
    }

    private static void validateReferences(JsonNode root, List<GateIssue> issues) {
        if (root == null || !root.isObject()) {
            return;
        }
        Set<String> functionalIds = collectIds(root, "functionalRequirements", "requirementId");
        Set<String> allRequirementIds = new HashSet<>(functionalIds);
        allRequirementIds.addAll(collectIds(root, "nonFunctionalRequirements", "requirementId"));

        checkSingleReference(root, issues, "acceptanceCriteria", "requirementId", functionalIds,
                "REQUIREMENT_REFERENCE_INVALID");
        checkSingleReference(root, issues, "traceability", "requirementId", functionalIds,
                "REQUIREMENT_REFERENCE_INVALID");
        checkRelatedReferences(root, issues, "actors", functionalIds, "REQUIREMENT_REFERENCE_INVALID");
        checkRelatedReferences(root, issues, "businessRules", functionalIds, "REQUIREMENT_REFERENCE_INVALID");
        checkRelatedReferences(root, issues, "exceptions", functionalIds, "REQUIREMENT_REFERENCE_INVALID");
        checkRelatedReferences(root, issues, "openQuestions", allRequirementIds, "RELATED_REQUIREMENT_REFERENCE_INVALID");
        checkRelatedReferences(root, issues, "assumptions", allRequirementIds, "RELATED_REQUIREMENT_REFERENCE_INVALID");
    }

    private static Set<String> collectIds(JsonNode root, String arrayName, String fieldName) {
        Set<String> ids = new HashSet<>();
        JsonNode array = root.get(arrayName);
        if (array == null || !array.isArray()) {
            return ids;
        }
        for (JsonNode item : array) {
            JsonNode value = item.get(fieldName);
            if (value != null && value.isTextual() && !value.asText().isBlank()) {
                ids.add(value.asText());
            }
        }
        return ids;
    }

    private static void checkSingleReference(JsonNode root, List<GateIssue> issues, String arrayName,
                                             String fieldName, Set<String> validIds, String ruleId) {
        JsonNode array = root.get(arrayName);
        if (array == null || !array.isArray()) {
            return;
        }
        for (int i = 0; i < array.size(); i++) {
            JsonNode value = array.get(i).get(fieldName);
            if (value == null || !value.isTextual() || value.asText().isBlank()) {
                continue;
            }
            if (!validIds.contains(value.asText())) {
                issues.add(issue(ruleId, path(arrayName, i, fieldName), "引用的需求 ID 不存在。",
                        "已存在的功能需求 ID", value.asText(), "修正引用或删除没有原文依据的关联。"));
            }
        }
    }

    private static void checkRelatedReferences(JsonNode root, List<GateIssue> issues, String arrayName,
                                               Set<String> validIds, String ruleId) {
        JsonNode array = root.get(arrayName);
        if (array == null || !array.isArray()) {
            return;
        }
        for (int i = 0; i < array.size(); i++) {
            JsonNode related = array.get(i).get("relatedRequirementIds");
            if (related == null || !related.isArray()) {
                continue;
            }
            for (int j = 0; j < related.size(); j++) {
                JsonNode value = related.get(j);
                if (value == null || !value.isTextual() || value.asText().isBlank()) {
                    continue;
                }
                if (!validIds.contains(value.asText())) {
                    issues.add(issue(ruleId,
                            path(arrayName, i, "relatedRequirementIds") + "[" + j + "]",
                            "关联的需求 ID 不存在。", "已存在的需求 ID", value.asText(),
                            "修正关联或保留空数组，不能为了通过门禁而猜测 ID。"));
                }
            }
        }
    }

    private static void validateSourceQuotes(String rawRequirement, JsonNode root, List<GateIssue> issues) {
        if (rawRequirement == null || rawRequirement.isBlank()) {
            issues.add(issue("SOURCE_TEXT_MISSING", "$.sourceText", "门禁没有收到原始需求文本，无法核对 sourceQuote。",
                    "非空原始需求文本", null, "把用户原文传入 GateInput.rawRequirement。"));
            return;
        }
        if (root == null || !root.isObject()) {
            return;
        }
        checkSourceQuotesInArray(rawRequirement, root, issues, "actors");
        checkSourceQuotesInArray(rawRequirement, root, issues, "functionalRequirements");
        checkSourceQuotesInArray(rawRequirement, root, issues, "nonFunctionalRequirements");
        checkSourceQuotesInArray(rawRequirement, root, issues, "businessRules");
        checkSourceQuotesInArray(rawRequirement, root, issues, "exceptions");
        checkSourceQuotesInArray(rawRequirement, root, issues, "traceability");
    }

    private static void checkSourceQuotesInArray(String rawRequirement, JsonNode root, List<GateIssue> issues,
                                                 String arrayName) {
        JsonNode array = root.get(arrayName);
        if (array == null || !array.isArray()) {
            return;
        }
        for (int i = 0; i < array.size(); i++) {
            JsonNode quote = array.get(i).get("sourceQuote");
            if (quote == null || !quote.isTextual() || quote.asText().isBlank()) {
                continue;
            }
            if (!rawRequirement.contains(quote.asText())) {
                issues.add(issue("SOURCE_QUOTE_NOT_FOUND", path(arrayName, i, "sourceQuote"),
                        "sourceQuote 不是原始需求文本的连续字面子串。", "原文中的连续片段",
                        quote.asText(), "复制原文片段，保持空格和标点一致；语义是否支持由 Reviewer 判断。"));
            }
        }
    }

    private static String path(String arrayName, int index, String fieldName) {
        return "$." + arrayName + "[" + index + "]." + fieldName;
    }

    private static GateIssue issue(String ruleId, String path, String message, String expected,
                                   String actual, String suggestion) {
        return new GateIssue(ruleId, GateIssue.Severity.ERROR, path, message, expected, actual, suggestion);
    }
}
