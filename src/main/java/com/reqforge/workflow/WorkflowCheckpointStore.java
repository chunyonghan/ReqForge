package com.reqforge.workflow;

import java.util.Optional;

/** 工作流检查点存储端口，当前实现是内存版，模块 6 再替换为 Redis/PostgreSQL。 */
public interface WorkflowCheckpointStore {

    void save(WorkflowCheckpoint checkpoint);

    Optional<WorkflowCheckpoint> find(String runId);
}
