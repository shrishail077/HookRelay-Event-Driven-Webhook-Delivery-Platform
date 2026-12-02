package com.hookrelay.dto;

import com.hookrelay.enums.DeliveryStatus;
import com.hookrelay.enums.EventType;
import java.time.Instant;
import java.util.UUID;

public record WebhookDeliveryResponse(
        UUID id,
        UUID eventId,
        EventType eventType,
        UUID endpointId,
        String endpointName,
        String endpointUrl,
        DeliveryStatus status,
        int attemptCount,
        int maxAttempts,
        Instant nextRetryAt,
        Integer lastHttpStatus,
        String lastError,
        Instant deliveredAt,
        Instant createdAt,
        Instant updatedAt
) {
}
