package com.hookrelay.dto;

import com.hookrelay.enums.EventType;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

public record WebhookEndpointResponse(
        UUID id,
        String name,
        String url,
        String secretKey,
        Set<EventType> subscribedEvents,
        boolean active,
        Instant createdAt,
        Instant updatedAt
) {
}
