package com.reqforge.domain.repository;

import com.reqforge.domain.entity.ExportRecord;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** 成果包导出记录的数据访问接口。 */
public interface ExportRecordRepository extends JpaRepository<ExportRecord, UUID> {

    /**
     * 幂等查询：同一 runId 和成果版本只能对应一条导出记录。
     * 数据库唯一约束负责最终兜底，方法查询只用于在写入前快速复用已有结果。
     */
    Optional<ExportRecord> findByRunIdAndArtifactVersion(String runId, Integer artifactVersion);

    /** 在导出前判断幂等键是否已存在，避免无意义地构造文件包。 */
    boolean existsByRunIdAndArtifactVersion(String runId, Integer artifactVersion);
}
