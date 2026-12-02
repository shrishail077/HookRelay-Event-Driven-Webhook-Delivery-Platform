package com.hookrelay.kafka.message;

import com.hookrelay.enums.EventType;
import java.time.Instant;
import java.util.UUID;

public record EventPublishedMessage(
        UUID eventId,
        EventType eventType,
        String source,
        String payload,
        Instant occurredAt
) {
}
