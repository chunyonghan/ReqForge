package com.reqforge.domain.repository;

import com.reqforge.domain.entity.RequirementArtifact;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** 成果版本的数据访问接口。 */
public interface RequirementArtifactRepository extends JpaRepository<RequirementArtifact, UUID> {

    /** 通过任务和版本定位一个成果，数据库有同名唯一约束保证最多一条。 */
    Optional<RequirementArtifact> findByTaskIdAndVersion(UUID taskId, Integer version);

    /** 按版本倒序读取任务的成果历史，便于审核页默认展示最新版本。 */
    List<RequirementArtifact> findByTaskIdOrderByVersionDesc(UUID taskId);

    /** 查询某次工作流运行产生的成果，便于指标和日志关联。 */
    List<RequirementArtifact> findByRunIdOrderByCreatedAtDesc(String runId);
}
