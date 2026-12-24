package com.elearning.integration;

import com.elearning.integration.connector.ConnectorService;
import com.elearning.integration.webhook.WebhookService;
import com.elearning.integration.webhook.Webhooks.IntegrationEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** After the business transaction commits, fan the event out to webhook endpoints and PUSH flows in the background. */
@Slf4j
@Component
public class IntegrationDispatcher {
    private final WebhookService webhooks;
    private final ConnectorService connectors;
    private final ThreadPoolTaskExecutor executor;

    public IntegrationDispatcher(WebhookService webhooks, ConnectorService connectors,
                                 @Qualifier("integrationExecutor") ThreadPoolTaskExecutor executor) {
        this.webhooks = webhooks;
        this.connectors = connectors;
        this.executor = executor;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void on(IntegrationEvent e) {
        try {
            executor.execute(() -> {
                try { webhooks.deliverAll(e); } catch (RuntimeException ex) { log.warn("Webhook dispatch {} failed: {}", e.event(), ex.getMessage()); }
                try { connectors.runPush(e); } catch (RuntimeException ex) { log.warn("Connector dispatch {} failed: {}", e.event(), ex.getMessage()); }
            });
        } catch (RuntimeException rejected) {
            log.error("Integration queue full; dropped {}", e.event());
        }
    }
}
