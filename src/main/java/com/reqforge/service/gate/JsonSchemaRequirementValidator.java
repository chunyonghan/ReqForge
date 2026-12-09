package com.reqforge.service.gate;

import com.fasterxml.jackson.databind.JsonNode;
import com.networknt.schema.Error;
import com.networknt.schema.InputFormat;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SchemaRegistryConfig;
import com.networknt.schema.SpecificationVersion;
import com.networknt.schema.path.PathType;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import org.springframework.core.io.ClassPathResource;

/**
 * 将冻结的 Draft 2020-12 契约变成可执行检查。
 * 学习映射：第 24 章参数校验；笔记外知识：networknt 2.x、JSONPath 和 Schema 缓存。
 * 校验器只读输入；不下载远程 Schema，不修补、不清洗模型产出的值。
 */
public class JsonSchemaRequirementValidator {
    private final String schemaPath;
    private volatile Schema schema;

    public JsonSchemaRequirementValidator(String schemaPath) {
        this.schemaPath = schemaPath;
    }

    /** 返回字段级结构错误；契约文件不可读时也要阻断，不能误报校验通过。 */
    public List<GateIssue> validate(JsonNode requirementJson) {
        if (requirementJson == null) {
            return List.of(failure("结构化需求 JSON 为空。", null));
        }
        try {
            return getSchema().validate(requirementJson).stream().map(error -> {
                var location = error.getInstanceLocation();
                // required/additionalProperties 的路径指向父对象，需补全具体属性。
                if (location != null && error.getProperty() != null
                        && ("required".equals(error.getKeyword())
                        || "additionalProperties".equals(error.getKeyword()))) {
                    location = location.append(error.getProperty());
                }
                String path = location == null ? "$" : location.toString();
                return new GateIssue("SCHEMA_INVALID", GateIssue.Severity.ERROR,
                        path.isBlank() ? "$" : path, error.getMessage(),
                        "符合 requirement-schema.json 的 " + error.getKeyword() + " 约束",
                        actualValue(error), "根据错误路径修正字段，不增添没有原文依据的内容。");
            }).toList();
        } catch (IOException | RuntimeException ex) {
            return List.of(failure("JSON Schema 检查器不可用，请检查契约路径或配置。",
                    ex.getClass().getSimpleName()));
        }
    }

    private Schema getSchema() throws IOException {
        if (schema != null) {
            return schema;
        }
        synchronized (this) {
            if (schema == null) {
                var config = SchemaRegistryConfig.builder()
                        .pathType(PathType.JSON_PATH).locale(Locale.ROOT).build();
                var registry = SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12,
                        builder -> builder.schemaRegistryConfig(config));
                schema = registry.getSchema(readSchemaText(), InputFormat.JSON);
            }
            return schema;
        }
    }

    private String readSchemaText() throws IOException {
        if (schemaPath == null || schemaPath.isBlank()) {
            throw new IOException("未配置 Schema 路径");
        }
        // 显式配置哪个文件就用哪个文件；不存在时禁止悄悄回退到另一份契约。
        if (schemaPath.startsWith("classpath:")) {
            return new ClassPathResource(schemaPath.substring("classpath:".length()))
                    .getContentAsString(StandardCharsets.UTF_8);
        }
        return Files.readString(Path.of(schemaPath), StandardCharsets.UTF_8);
    }

    private static String actualValue(Error error) {
        if ("required".equals(error.getKeyword())) {
            return null;
        }
        JsonNode node = error.getInstanceNode();
        if (node == null || node.isNull()) {
            return null;
        }
        // 反馈标量值或类型即可，避免把整份需求 JSON 重复塞进修复 Prompt。
        return node.isValueNode() ? node.asText() : node.getNodeType().name();
    }

    private static GateIssue failure(String message, String actual) {
        return new GateIssue("SCHEMA_INVALID", GateIssue.Severity.ERROR, "$.requirementJson",
                message, "可用的契约与 JSON 对象", actual, "先检查输入和校验器配置，再执行门禁。");
    }
}
