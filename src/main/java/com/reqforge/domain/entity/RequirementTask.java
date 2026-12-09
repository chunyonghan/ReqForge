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
import org.hibernate.annotations.UpdateTimestamp;

/**
 * 一次需求分析任务的持久化对象。
 *
 * <p>学习映射：课程中的分层设计、Service 事务边界和状态管理可以在这里对应到真实对象。
 * 笔记外知识：JPA Entity 是 Java 对象与关系数据库表之间的映射契约；真正的状态流转仍由业务服务负责。</p>
 *
 * <p>这个实体只保存原始需求和任务生命周期，不把 AI 中间状态塞进关系表。
 * 中间状态后续由工作流状态对象管理，最终可审计的成果写入 {@link RequirementArtifact}。</p>
 */
@Entity
@Table(name = "requirement_task")
public class RequirementTask {

    /** 数据库主键；GenerationType.UUID 由 Hibernate 生成 UUID，避免应用自行拼接字符串主键。 */
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "task_id", nullable = false, updatable = false)
    private UUID taskId;

    /** Graph/工作流会话标识；同一会话可以包含多次独立任务。 */
    @Column(name = "thread_id", nullable = false, length = 128)
    private String threadId;

    /** 用户原始输入，必须保留用于溯源、重放和论文实验复现。 */
    @Column(name = "raw_requirement", nullable = false, columnDefinition = "text")
    private String rawRequirement;

    /** 任务级状态；数据库 CHECK 约束会拦截未定义的状态值。 */
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private Status status = Status.CREATED;

    /** 创建时间由 Hibernate 记录；数据库默认值覆盖直接 SQL 插入场景。 */
    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** 最近修改时间由 Hibernate 在更新实体时刷新。 */
    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /** JPA 要求无参构造器；限制为 protected 防止业务代码误造空任务。 */
    protected RequirementTask() {
    }

    /**
     * 创建一个待处理任务。
     *
     * @param threadId 工作流会话标识
     * @param rawRequirement 用户原始需求文本
     */
    public RequirementTask(String threadId, String rawRequirement) {
        this.threadId = requireNonBlank(threadId, "threadId");
        this.rawRequirement = requireNonBlank(rawRequirement, "rawRequirement");
        this.status = Status.CREATED;
    }

    private static String requireNonBlank(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(fieldName + " must not be blank");
        }
        return value;
    }

    public UUID getTaskId() {
        return taskId;
    }

    public String getThreadId() {
        return threadId;
    }

    public void setThreadId(String threadId) {
        this.threadId = requireNonBlank(threadId, "threadId");
    }

    public String getRawRequirement() {
        return rawRequirement;
    }

    public void setRawRequirement(String rawRequirement) {
        this.rawRequirement = requireNonBlank(rawRequirement, "rawRequirement");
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

    /** 任务生命周期状态，名称必须与 V1 迁移脚本中的 CHECK 集合保持一致。 */
    public enum Status {
        CREATED,
        PROCESSING,
        WAITING_REVIEW,
        COMPLETED,
        FAILED
    }
}
