package com.elearning.integration.webhook;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface WebhookEndpointRepository extends JpaRepository<WebhookEndpoint, Long> {
    List<WebhookEndpoint> findAllByOrderByCreatedAtDesc();

    /** Active endpoints for the event (or "*"), scoped to the organisation when the endpoint has one. */
    @Query("""
            select w from WebhookEndpoint w
            where w.active = true and (w.eventType = :event or w.eventType = '*')
              and (w.companyId is null or w.companyId = :companyId)
            """)
    List<WebhookEndpoint> findTargets(@Param("event") String event, @Param("companyId") Long companyId);

    /** Rows of [eventType, companyId] for every active endpoint (listener cache). */
    @Query("select w.eventType, w.companyId from WebhookEndpoint w where w.active = true")
    List<Object[]> activeSubscriptions();
}
