package com.elearning.tenant;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.elearning.integration.connector.ConnectorService;
import com.elearning.integration.webhook.ListenerRegistry;
import com.elearning.integration.webhook.WebhookService;
import com.elearning.mail.MailService;

/** Background jobs, run once for the platform and once for every active school. */
@Component
public class TenantJobs {
    private final TenantRegistry tenants;
    private final ConnectorService connectors;
    private final WebhookService webhooks;
    private final ListenerRegistry listeners;
    private final MailService mail;

    public TenantJobs(TenantRegistry tenants, ConnectorService connectors, WebhookService webhooks, ListenerRegistry listeners, MailService mail) {
        this.tenants = tenants;
        this.connectors = connectors;
        this.webhooks = webhooks;
        this.listeners = listeners;
        this.mail = mail;
    }

    /** Every minute: connector pulls that are due. */
    @Scheduled(fixedDelay = 60_000, initialDelay = 45_000)
    public void duePulls() {
        tenants.forEachActive(connectors::runDuePulls);
    }

    /** Every 30 s: webhook deliveries waiting for a retry. */
    @Scheduled(fixedDelay = 30_000, initialDelay = 30_000)
    public void webhookRetries() {
        tenants.forEachActive(webhooks::retryDue);
    }

    /** At start-up and every 2 minutes: which events anyone listens to. */
    @EventListener(ApplicationReadyEvent.class)
    @Scheduled(fixedDelay = 120_000, initialDelay = 120_000)
    public void listenerSnapshots() {
        tenants.forEachActive(listeners::refresh);
    }

    /** Nightly clean-up of old webhook deliveries and email history. */
    @Scheduled(cron = "0 30 3 * * *")
    public void purge() {
        tenants.forEachActive(() -> {
            webhooks.purgeOld();
            mail.purgeOld();
        });
    }
}
