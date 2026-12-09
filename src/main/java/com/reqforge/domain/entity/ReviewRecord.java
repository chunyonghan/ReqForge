package com.reqforge.domain.entity;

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

/**
 * 针对一个具体成果版本的人工审核记录。
 *
 * <p>学习映射：对应课程中的审计日志和人工确认流程。
 * 笔记外知识：通过数据库复合外键把 {@code taskId} 与 {@code artifactId} 一起约束，
 * 防止把任务 A 的审核误写到任务 B 的成果上。</p>
 */
@Entity
@Table(name = "review_record")
public class ReviewRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "review_id", nullable = false, updatable = false)
    private UUID reviewId;

    /** 所属任务；与 artifactId 共同组成数据库复合外键。 */
    @Column(name = "task_id", nullable = false, updatable = false)
    private UUID taskId;

    /** 实际被审核的成果 ID，不能只依赖任务 ID。 */
    @Column(name = "artifact_id", nullable = false, updatable = false)
    private UUID artifactId;

    /** 人工决定：通过、要求修改或拒绝。 */
    @Enumerated(EnumType.STRING)
    @Column(name = "decision", nullable = false, length = 16)
    private Decision decision;

    /** 审核意见；EDIT 和 REJECT 时建议填写具体原因，便于修复节点读取。 */
    @Column(name = "comment", columnDefinition = "text")
    private String comment;

    /** 审核人标识；当前可为用户名，后续接入认证后可替换为用户 ID。 */
    @Column(name = "reviewer", nullable = false, length = 128, updatable = false)
    private String reviewer;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected ReviewRecord() {
    }

    public ReviewRecord(UUID taskId, UUID artifactId, Decision decision, String comment, String reviewer) {
        this.taskId = Objects.requireNonNull(taskId, "taskId must not be null");
        this.artifactId = Objects.requireNonNull(artifactId, "artifactId must not be null");
        this.decision = Objects.requireNonNull(decision, "decision must not be null");
        this.comment = comment;
        this.reviewer = requireNonBlank(reviewer, "reviewer");
    }

    private static String requireNonBlank(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(fieldName + " must not be blank");
        }
        return value;
    }

    public UUID getReviewId() {
        return reviewId;
    }

    public UUID getTaskId() {
        return taskId;
    }

    public UUID getArtifactId() {
        return artifactId;
    }

    public Decision getDecision() {
        return decision;
    }

    public void setDecision(Decision decision) {
        this.decision = Objects.requireNonNull(decision, "decision must not be null");
    }

    public String getComment() {
        return comment;
    }

    public void setComment(String comment) {
        this.comment = comment;
    }

    public String getReviewer() {
        return reviewer;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public enum Decision {
        APPROVE,
        EDIT,
        REJECT
    }
}
