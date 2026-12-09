package com.reqforge.domain.repository;

import com.reqforge.domain.entity.ReviewRecord;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** 人工审核记录的数据访问接口。 */
public interface ReviewRecordRepository extends JpaRepository<ReviewRecord, UUID> {

    /** 读取某个成果的完整审核轨迹，按发生时间倒序展示。 */
    List<ReviewRecord> findByTaskIdAndArtifactIdOrderByCreatedAtDesc(UUID taskId, UUID artifactId);

    /** 查询某项审核决定，便于统计人工通过率和修改率。 */
    List<ReviewRecord> findByDecisionOrderByCreatedAtDesc(ReviewRecord.Decision decision);
}
