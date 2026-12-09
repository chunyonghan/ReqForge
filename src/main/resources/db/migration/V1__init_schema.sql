-- ReqForge 初始业务表。
--
-- 学习映射：课程中的数据库设计、事务和分层知识可以在这里对应到真实工程。
-- 笔记外知识：Flyway 迁移脚本、PostgreSQL JSONB、复合外键和数据库 CHECK 约束。
-- 设计原则：数据库负责守住不可违反的结构规则，业务服务负责状态流转和语义判断。

-- gen_random_uuid() 用于数据库直接插入时生成 UUID；JPA 写入时也会由 Hibernate 生成 UUID。
CREATE EXTENSION IF NOT EXISTS pgcrypto;

CREATE TABLE requirement_task (
    task_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    thread_id VARCHAR(128) NOT NULL,
    raw_requirement TEXT NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'CREATED',
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_requirement_task_raw_requirement_not_blank
        CHECK (btrim(raw_requirement) <> ''),
    CONSTRAINT ck_requirement_task_status
        CHECK (status IN ('CREATED', 'PROCESSING', 'WAITING_REVIEW', 'COMPLETED', 'FAILED'))
);

COMMENT ON TABLE requirement_task IS '一次需求分析任务，保存用户原始需求和工作流生命周期状态。';
COMMENT ON COLUMN requirement_task.thread_id IS '工作流会话标识；同一会话可以产生多个需求任务。';
COMMENT ON COLUMN requirement_task.raw_requirement IS '用户提交的原始需求文本，作为后续抽取和溯源的唯一输入。';
COMMENT ON COLUMN requirement_task.status IS '任务状态：CREATED、PROCESSING、WAITING_REVIEW、COMPLETED、FAILED。';

CREATE INDEX idx_requirement_task_thread_created
    ON requirement_task (thread_id, created_at DESC);
CREATE INDEX idx_requirement_task_status_created
    ON requirement_task (status, created_at DESC);

CREATE TABLE requirement_artifact (
    artifact_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    task_id UUID NOT NULL,
    run_id VARCHAR(128) NOT NULL,
    version INTEGER NOT NULL,
    requirement_json JSONB NOT NULL,
    srs_content TEXT,
    plantuml_code TEXT,
    mermaid_code TEXT,
    status VARCHAR(32) NOT NULL DEFAULT 'GENERATED',
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_requirement_artifact_task_version
        UNIQUE (task_id, version),
    CONSTRAINT uq_requirement_artifact_task_artifact
        UNIQUE (task_id, artifact_id),
    CONSTRAINT uq_requirement_artifact_task_artifact_version
        UNIQUE (task_id, artifact_id, version),
    CONSTRAINT fk_requirement_artifact_task
        FOREIGN KEY (task_id) REFERENCES requirement_task (task_id) ON DELETE CASCADE,
    CONSTRAINT ck_requirement_artifact_version_positive
        CHECK (version > 0),
    CONSTRAINT ck_requirement_artifact_run_id_not_blank
        CHECK (btrim(run_id) <> ''),
    CONSTRAINT ck_requirement_artifact_status
        CHECK (status IN ('GENERATED', 'GATE_FAILED', 'READY_FOR_REVIEW', 'APPROVED', 'REJECTED', 'EXPORTED'))
);

COMMENT ON TABLE requirement_artifact IS '一次任务生成的、可审核和可导出的需求分析成果版本。';
COMMENT ON COLUMN requirement_artifact.requirement_json IS '符合 data/contract/requirement-schema.json 的结构化需求结果。';
COMMENT ON COLUMN requirement_artifact.srs_content IS 'Writer 生成的 SRS 正文；允许为空以支持门禁失败时保留中间成果。';
COMMENT ON COLUMN requirement_artifact.plantuml_code IS 'PlantUML 源码，与 Mermaid 源码分开保存，避免渲染器和门禁规则混用。';
COMMENT ON COLUMN requirement_artifact.mermaid_code IS 'Mermaid 源码，与 PlantUML 源码分开保存。';
COMMENT ON COLUMN requirement_artifact.status IS '成果状态：GENERATED、GATE_FAILED、READY_FOR_REVIEW、APPROVED、REJECTED、EXPORTED。';

CREATE INDEX idx_requirement_artifact_task_version
    ON requirement_artifact (task_id, version DESC);
CREATE INDEX idx_requirement_artifact_run_id
    ON requirement_artifact (run_id);
CREATE INDEX idx_requirement_artifact_status_created
    ON requirement_artifact (status, created_at DESC);

CREATE TABLE review_record (
    review_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    task_id UUID NOT NULL,
    artifact_id UUID NOT NULL,
    decision VARCHAR(16) NOT NULL,
    comment TEXT,
    reviewer VARCHAR(128) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_review_record_artifact_of_task
        FOREIGN KEY (task_id, artifact_id)
        REFERENCES requirement_artifact (task_id, artifact_id)
        ON DELETE CASCADE,
    CONSTRAINT ck_review_record_reviewer_not_blank
        CHECK (btrim(reviewer) <> ''),
    CONSTRAINT ck_review_record_decision
        CHECK (decision IN ('APPROVE', 'EDIT', 'REJECT'))
);

COMMENT ON TABLE review_record IS '针对具体成果版本的人工审核记录；保留每次决策和意见，便于审计和论文复现。';
COMMENT ON COLUMN review_record.artifact_id IS '审核对象的成果 ID，不能只通过 task_id 模糊关联。';
COMMENT ON COLUMN review_record.decision IS '审核决定：APPROVE、EDIT、REJECT。';

CREATE INDEX idx_review_record_artifact_created
    ON review_record (task_id, artifact_id, created_at DESC);
CREATE INDEX idx_review_record_reviewer_created
    ON review_record (reviewer, created_at DESC);

CREATE TABLE export_record (
    export_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    task_id UUID NOT NULL,
    artifact_id UUID NOT NULL,
    run_id VARCHAR(128) NOT NULL,
    artifact_version INTEGER NOT NULL,
    bundle_path TEXT NOT NULL,
    manifest_json JSONB NOT NULL DEFAULT '{}'::JSONB,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_export_record_run_version
        UNIQUE (run_id, artifact_version),
    CONSTRAINT fk_export_record_artifact_version
        FOREIGN KEY (task_id, artifact_id, artifact_version)
        REFERENCES requirement_artifact (task_id, artifact_id, version)
        ON DELETE CASCADE,
    CONSTRAINT ck_export_record_run_id_not_blank
        CHECK (btrim(run_id) <> ''),
    CONSTRAINT ck_export_record_bundle_path_not_blank
        CHECK (btrim(bundle_path) <> ''),
    CONSTRAINT ck_export_record_artifact_version_positive
        CHECK (artifact_version > 0),
    CONSTRAINT ck_export_record_status
        CHECK (status IN ('PENDING', 'SUCCEEDED', 'FAILED'))
);

COMMENT ON TABLE export_record IS '一次成果包/清单导出的幂等记录，不把一个 SRS 或一张图拆成多条导出记录。';
COMMENT ON COLUMN export_record.bundle_path IS '成果包的文件路径或对象存储键；manifest_json 记录包内清单。';
COMMENT ON COLUMN export_record.manifest_json IS '导出包内文件、版本和校验信息的 JSON 清单。';
COMMENT ON COLUMN export_record.run_id IS '一次工作流运行标识，与 artifact_version 组成幂等键。';

CREATE INDEX idx_export_record_artifact_created
    ON export_record (task_id, artifact_id, artifact_version, created_at DESC);
CREATE INDEX idx_export_record_status_created
    ON export_record (status, created_at DESC);
