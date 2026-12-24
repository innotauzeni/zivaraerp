package com.elearning.integration.connector;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface RunRepository extends JpaRepository<IntegrationRun, Long> {
    @EntityGraph(attributePaths = "flow")
    @Query(value = """
            select r from IntegrationRun r
            where (:flowId is null or r.flow.id = :flowId) and (:status is null or r.status = :status)
            order by r.createdAt desc, r.id desc
            """,
            countQuery = """
            select count(r) from IntegrationRun r
            where (:flowId is null or r.flow.id = :flowId) and (:status is null or r.status = :status)
            """)
    Page<IntegrationRun> search(@Param("flowId") Long flowId, @Param("status") IntegrationRun.Status status, Pageable pageable);
}
