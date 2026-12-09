package com.reqforge.workflow;

import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.springframework.stereotype.Component;

/**
 * 线程安全的内存检查点实现。
 *
 * <p>它解决的是单进程调试时无法观察工作流当前节点的问题，不宣称支持重启恢复；
 * 真正的持久化属于模块 6。</p>
 */
@Component
public class InMemoryWorkflowCheckpointStore implements WorkflowCheckpointStore {

    private final ConcurrentMap<String, WorkflowCheckpoint> checkpoints = new ConcurrentHashMap<>();

    @Override
    public void save(WorkflowCheckpoint checkpoint) {
        checkpoints.put(checkpoint.runId(), checkpoint);
    }

    @Override
    public Optional<WorkflowCheckpoint> find(String runId) {
        if (runId == null || runId.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(checkpoints.get(runId));
    }
}
