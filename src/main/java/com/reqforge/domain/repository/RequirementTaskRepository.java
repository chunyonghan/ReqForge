package com.reqforge.domain.repository;

import com.reqforge.domain.entity.RequirementTask;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 需求任务的数据访问接口。
 *
 * <p>学习映射：Spring Data JPA 会根据方法名生成查询，减少重复 DAO 样板代码；
 * 复杂查询仍应在需要时显式写 JPQL 或 Specification，不能让方法名无限增长。</p>
 */
public interface RequirementTaskRepository extends JpaRepository<RequirementTask, UUID> {

    /** 查询某个工作流会话下的任务，最新创建的任务排在前面。 */
    List<RequirementTask> findByThreadIdOrderByCreatedAtDesc(String threadId);

    /** 为后台恢复或监控页面查询指定状态的任务。 */
    List<RequirementTask> findByStatusOrderByCreatedAtDesc(RequirementTask.Status status);
}
