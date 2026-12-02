package com.hookrelay.dto;

import com.fasterxml.jackson.databind.JsonNode;
import com.hookrelay.enums.EventType;
import java.time.Instant;
import java.util.UUID;

public record WebhookEventResponse(
        UUID id,
        EventType eventType,
        String source,
        String idempotencyKey,
        JsonNode payload,
        Instant createdAt
) {
}
