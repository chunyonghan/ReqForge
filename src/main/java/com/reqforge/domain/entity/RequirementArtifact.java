package com.reqforge.domain.entity;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

/**
 * 需求分析成果的一个版本。
 *
 * <p>学习映射：课程中的 DTO/领域对象分离思想体现在这里；实体负责持久化，门禁和 Writer 负责生成与校验。
 * 笔记外知识：{@code @JdbcTypeCode(SqlTypes.JSON)} 让 Hibernate 把 Jackson JsonNode 映射为 PostgreSQL JSONB。</p>
 *
 * <p>成果同时保存结构化需求、SRS、PlantUML 和 Mermaid 四种产物。
 * 图字段拆开后，每一种语法可以独立校验、修复和计量，避免一个 diagramCode 字段掩盖具体失败原因。</p>
 */
@Entity
@Table(name = "requirement_artifact")
public class RequirementArtifact {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "artifact_id", nullable = false, updatable = false)
    private UUID artifactId;

    /** 所属任务 UUID；数据库同时用它参与复合外键，防止跨任务误关联。 */
    @Column(name = "task_id", nullable = false, updatable = false)
    private UUID taskId;

    /** 生成该成果的工作流运行标识，用于追踪本次运行的 token、耗时和修复轮次。 */
    @Column(name = "run_id", nullable = false, length = 128, updatable = false)
    private String runId;

    /** 同一任务内单调递增的成果版本号。 */
    @Column(name = "version", nullable = false, updatable = false)
    private Integer version;

    /**
     * 符合 data/contract/requirement-schema.json 的结构化需求。
     * JSONB 保留可查询结构，也避免把每个数组字段拆成大量低价值关联表。
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "requirement_json", nullable = false, columnDefinition = "jsonb")
    private JsonNode requirementJson;

    /** Writer 生成的 SRS 正文；门禁失败时允许为空，以便保存可诊断的中间成果。 */
    @Column(name = "srs_content", columnDefinition = "text")
    private String srsContent;

    /** PlantUML 源码，交给 PlantUML 真实子进程校验。 */
    @Column(name = "plantuml_code", columnDefinition = "text")
    private String plantumlCode;

    /** Mermaid 源码，交给 Mermaid 语法预检。 */
    @Column(name = "mermaid_code", columnDefinition = "text")
    private String mermaidCode;

    /** 成果状态；门禁和人工审核只允许通过服务层改变状态。 */
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private Status status = Status.GENERATED;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected RequirementArtifact() {
    }

    /**
     * 创建成果版本。
     *
     * @param taskId 所属任务
     * @param runId 生成该成果的工作流运行标识
     * @param version 任务内版本号，从 1 开始
     * @param requirementJson 结构化需求 JSON
     */
    public RequirementArtifact(UUID taskId, String runId, Integer version, JsonNode requirementJson) {
        this.taskId = Objects.requireNonNull(taskId, "taskId must not be null");
        this.runId = requireNonBlank(runId, "runId");
        if (version == null || version < 1) {
            throw new IllegalArgumentException("version must be positive");
        }
        this.version = version;
        this.requirementJson = Objects.requireNonNull(requirementJson, "requirementJson must not be null");
        this.status = Status.GENERATED;
    }

    private static String requireNonBlank(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(fieldName + " must not be blank");
        }
        return value;
    }

    public UUID getArtifactId() {
        return artifactId;
    }

    public UUID getTaskId() {
        return taskId;
    }

    public String getRunId() {
        return runId;
    }

    public Integer getVersion() {
        return version;
    }

    public JsonNode getRequirementJson() {
        return requirementJson;
    }

    public void setRequirementJson(JsonNode requirementJson) {
        this.requirementJson = Objects.requireNonNull(requirementJson, "requirementJson must not be null");
    }

    public String getSrsContent() {
        return srsContent;
    }

    public void setSrsContent(String srsContent) {
        this.srsContent = srsContent;
    }

    public String getPlantumlCode() {
        return plantumlCode;
    }

    public void setPlantumlCode(String plantumlCode) {
        this.plantumlCode = plantumlCode;
    }

    public String getMermaidCode() {
        return mermaidCode;
    }

    public void setMermaidCode(String mermaidCode) {
        this.mermaidCode = mermaidCode;
    }

    public Status getStatus() {
        return status;
    }

    public void setStatus(Status status) {
        this.status = Objects.requireNonNull(status, "status must not be null");
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public enum Status {
        GENERATED,
        GATE_FAILED,
        READY_FOR_REVIEW,
        APPROVED,
        REJECTED,
        EXPORTED
    }
}
