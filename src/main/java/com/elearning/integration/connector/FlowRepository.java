package com.elearning.integration.connector;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface FlowRepository extends JpaRepository<IntegrationFlow, Long> {
    @EntityGraph(attributePaths = "connection")
    List<IntegrationFlow> findAllByOrderByCreatedAtDesc();

    long countByConnectionId(Long connectionId);

    @EntityGraph(attributePaths = "connection")
    @Query("""
            select f from IntegrationFlow f
            where f.active = true and f.connection.active = true
              and f.direction = com.elearning.integration.connector.IntegrationFlow.Direction.PUSH
              and (f.eventType = :event or f.eventType = '*')
            """)
    List<IntegrationFlow> pushTargets(@Param("event") String event);

    @Query("""
            select f.id from IntegrationFlow f
            where f.active = true and f.connection.active = true
              and f.direction = com.elearning.integration.connector.IntegrationFlow.Direction.PULL
              and f.scheduleMinutes is not null and f.scheduleMinutes > 0
              and (f.nextRunAt is null or f.nextRunAt <= :now)
            """)
    List<Long> duePulls(@Param("now") LocalDateTime now);

    @Query("""
            select distinct f.eventType from IntegrationFlow f
            where f.active = true and f.connection.active = true
              and f.direction = com.elearning.integration.connector.IntegrationFlow.Direction.PUSH
            """)
    List<String> activePushEvents();
}
