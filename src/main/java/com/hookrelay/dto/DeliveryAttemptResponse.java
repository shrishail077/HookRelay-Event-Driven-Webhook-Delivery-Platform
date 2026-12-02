package com.hookrelay.dto;

import com.hookrelay.enums.DeliveryStatus;
import java.time.Instant;
import java.util.UUID;

public record DeliveryAttemptResponse(
        UUID id,
        UUID deliveryId,
        UUID eventId,
        UUID endpointId,
        int attemptNumber,
        Instant requestTimestamp,
        Instant responseTimestamp,
        Integer httpStatusCode,
        String responseBody,
        String errorDescription,
        Long durationMs,
        DeliveryStatus status
) {
}
