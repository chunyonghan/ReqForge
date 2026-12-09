package com.reqforge.domain.entity;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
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
 * 成果包/清单的导出记录。
 *
 * <p>学习映射：对应课程中的幂等、持久化和异常恢复知识。
 * 笔记外知识：导出动作使用数据库唯一约束实现幂等，重复提交同一个 {@code runId + artifactVersion}
 * 不会产生第二条导出记录。</p>
 */
@Entity
@Table(name = "export_record")
public class ExportRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "export_id", nullable = false, updatable = false)
    private UUID exportId;

    /** 所属任务；与 artifactId、artifactVersion 共同绑定具体成果。 */
    @Column(name = "task_id", nullable = false, updatable = false)
    private UUID taskId;

    /** 被导出的成果 ID。 */
    @Column(name = "artifact_id", nullable = false, updatable = false)
    private UUID artifactId;

    /** 工作流运行标识；和 artifactVersion 组成数据库幂等键。 */
    @Column(name = "run_id", nullable = false, length = 128, updatable = false)
    private String runId;

    /** 被导出的成果版本，数据库复合外键保证它确实属于 artifactId。 */
    @Column(name = "artifact_version", nullable = false, updatable = false)
    private Integer artifactVersion;

    /** 成果包的文件路径或对象存储键。 */
    @Column(name = "bundle_path", nullable = false, columnDefinition = "text")
    private String bundlePath;

    /**
     * 包内清单和校验信息。
     * JSONB 让后续增加文件列表字段时不必立即扩展关系表列。
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "manifest_json", nullable = false, columnDefinition = "jsonb")
    private JsonNode manifestJson = JsonNodeFactory.instance.objectNode();

    /** 导出生命周期状态。 */
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private Status status = Status.PENDING;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ExportRecord() {
    }

    public ExportRecord(UUID taskId, UUID artifactId, String runId, Integer artifactVersion, String bundlePath) {
        this.taskId = Objects.requireNonNull(taskId, "taskId must not be null");
        this.artifactId = Objects.requireNonNull(artifactId, "artifactId must not be null");
        this.runId = requireNonBlank(runId, "runId");
        if (artifactVersion == null || artifactVersion < 1) {
            throw new IllegalArgumentException("artifactVersion must be positive");
        }
        this.artifactVersion = artifactVersion;
        this.bundlePath = requireNonBlank(bundlePath, "bundlePath");
        this.status = Status.PENDING;
    }

    private static String requireNonBlank(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(fieldName + " must not be blank");
        }
        return value;
    }

    public UUID getExportId() {
        return exportId;
    }

    public UUID getTaskId() {
        return taskId;
    }

    public UUID getArtifactId() {
        return artifactId;
    }

    public String getRunId() {
        return runId;
    }

    public Integer getArtifactVersion() {
        return artifactVersion;
    }

    public String getBundlePath() {
        return bundlePath;
    }

    public void setBundlePath(String bundlePath) {
        this.bundlePath = requireNonBlank(bundlePath, "bundlePath");
    }

    public JsonNode getManifestJson() {
        return manifestJson;
    }

    public void setManifestJson(JsonNode manifestJson) {
        this.manifestJson = Objects.requireNonNull(manifestJson, "manifestJson must not be null");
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
        PENDING,
        SUCCEEDED,
        FAILED
    }
}
