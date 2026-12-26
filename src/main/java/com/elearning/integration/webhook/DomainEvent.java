package com.elearning.integration.webhook;

/** Every business event, raised in-process regardless of webhook subscriptions (for xAPI and LMS grade return). */
public record DomainEvent(WebhookEvent event, Object documentId, Object document) {
}
