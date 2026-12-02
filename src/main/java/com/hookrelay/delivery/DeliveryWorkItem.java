package com.hookrelay.delivery;

import com.hookrelay.enums.EventType;
import java.util.UUID;

public record DeliveryWorkItem(
        UUID deliveryId,
        UUID eventId,
        EventType eventType,
        String payload,
        UUID endpointId,
        String endpointUrl,
        String secretKey,
        boolean endpointActive,
        int attemptCount,
        int maxAttempts
) {
}
