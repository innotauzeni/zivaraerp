package com.elearning.integration.webhook;

import com.elearning.integration.connector.FlowRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.Set;

/**
 * Remembers which events anyone listens to (active webhook endpoints + active PUSH flows), so publishing an
 * event nobody wants costs nothing. Refreshed on change and every two minutes as a safety net.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ListenerRegistry {
    private final WebhookEndpointRepository endpoints;
    private final FlowRepository flows;

    private record Snapshot(Set<String> global, Set<String> scoped, boolean all) {
    }

    private static final Snapshot EMPTY = new Snapshot(Set.of(), Set.of(), false);
    /** One snapshot per school (tenant code). */
    private final java.util.Map<String, Snapshot> snapshots = new java.util.concurrent.ConcurrentHashMap<>();

    public boolean isListened(WebhookEvent event, Long companyId) {
        Snapshot s = snapshots.getOrDefault(com.elearning.tenant.TenantContext.code(), EMPTY);
        if (s.all || s.global.contains(event.name())) return true;
        return companyId != null && (s.scoped.contains(event.name() + "@" + companyId) || s.scoped.contains("*@" + companyId));
    }

    /** Re-reads the current school's subscriptions (TenantJobs runs this for every school). */
    public void refresh() {
        try {
            Set<String> global = new HashSet<>(), scoped = new HashSet<>();
            boolean all = false;
            for (Object[] row : endpoints.activeSubscriptions()) {
                String ev = (String) row[0];
                Long company = (Long) row[1];
                if (company == null) {
                    if (WebhookEvent.ALL.equals(ev)) all = true;
                    global.add(ev);
                } else {
                    scoped.add(ev + "@" + company);
                }
            }
            for (String ev : flows.activePushEvents()) {
                if (WebhookEvent.ALL.equals(ev)) all = true;
                global.add(ev);
            }
            snapshots.put(com.elearning.tenant.TenantContext.code(), new Snapshot(Set.copyOf(global), Set.copyOf(scoped), all));
        } catch (RuntimeException e) {
            log.warn("Could not refresh integration listeners: {}", e.getMessage());
        }
    }
}
