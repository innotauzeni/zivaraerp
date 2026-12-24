package com.elearning.integration.webhook;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface WebhookDeliveryRepository extends JpaRepository<WebhookDelivery, Long> {
    @EntityGraph(attributePaths = "endpoint")
    @Query(value = """
            select d from WebhookDelivery d
            where (:endpointId is null or d.endpoint.id = :endpointId)
              and (:status is null or d.status = :status)
              and (:event is null or d.eventType = :event)
              and (:q is null or lower(d.documentId) like :q or lower(d.payload) like :q)
            order by d.createdAt desc, d.id desc
            """,
            countQuery = """
            select count(d) from WebhookDelivery d
            where (:endpointId is null or d.endpoint.id = :endpointId)
              and (:status is null or d.status = :status)
              and (:event is null or d.eventType = :event)
              and (:q is null or lower(d.documentId) like :q or lower(d.payload) like :q)
            """)
    Page<WebhookDelivery> search(@Param("endpointId") Long endpointId, @Param("status") WebhookDelivery.Status status,
                                 @Param("event") String event, @Param("q") String q, Pageable pageable);

    @Query("select d.id from WebhookDelivery d where d.status = com.elearning.integration.webhook.WebhookDelivery.Status.RETRYING and d.nextAttemptAt <= :now order by d.nextAttemptAt")
    List<Long> dueForRetry(@Param("now") LocalDateTime now, Pageable pageable);

    /** Rows of [status, count] since a moment (dashboard numbers). */
    @Query("select d.status, count(d) from WebhookDelivery d where d.createdAt >= :since group by d.status")
    List<Object[]> countByStatusSince(@Param("since") LocalDateTime since);

    @Modifying
    @Query("delete from WebhookDelivery d where d.createdAt < :before and d.status in (com.elearning.integration.webhook.WebhookDelivery.Status.SUCCESS, com.elearning.integration.webhook.WebhookDelivery.Status.FAILED)")
    int purgeBefore(@Param("before") LocalDateTime before);
}
