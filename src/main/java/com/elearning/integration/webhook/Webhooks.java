package com.elearning.integration.webhook;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/**
 * The one call services make: {@code webhooks.publish(WebhookEvent.CoursePublished, id, companyId, dto)}.
 * Builds the envelope now (inside the caller's transaction, so lazy data is readable) and hands it to the
 * dispatcher, which sends it only after the transaction commits. Cheap no-op when nothing listens.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class Webhooks {
    public static final int PAYLOAD_VERSION = 1;
    private static final DateTimeFormatter OCCURRED = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSSSS'Z'").withZone(ZoneOffset.UTC);

    private final ApplicationEventPublisher events;
    private final ListenerRegistry listeners;
    private final JsonMapper mapper;

    /** Published to the Spring event bus; handled after commit by {@code IntegrationDispatcher}. */
    public record IntegrationEvent(WebhookEvent event, Long companyId, ObjectNode envelope) {
    }

    public void publish(WebhookEvent event, Object documentId, Long companyId, Object document) {
        try {
            // always: in-process listeners (xAPI records, LMS grade return) get every learning event
            events.publishEvent(new DomainEvent(event, documentId, document));
        } catch (RuntimeException e) {
            log.warn("Could not publish domain event {}: {}", event, e.getMessage());
        }
        try {
            if (!listeners.isListened(event, companyId)) return;
            events.publishEvent(new IntegrationEvent(event, companyId, envelope(event, documentId, companyId, document)));
        } catch (RuntimeException e) {
            // integrations must never break the business action
            log.warn("Could not publish {}: {}", event, e.getMessage());
        }
    }

    public ObjectNode envelope(WebhookEvent event, Object documentId, Long companyId, Object document) {
        ObjectNode env = mapper.createObjectNode();
        env.put("eventType", event.name());
        env.put("occurredAt", OCCURRED.format(Instant.now()));
        if (companyId == null) env.putNull("companyId"); else env.put("companyId", companyId);
        env.put("documentType", event.documentType());
        if (documentId == null) env.putNull("documentId"); else env.put("documentId", String.valueOf(documentId));
        env.put("payloadVersion", PAYLOAD_VERSION);
        JsonNode doc = document == null ? mapper.nullNode() : mapper.valueToTree(document);
        env.set("document", doc);
        return env;
    }
}
