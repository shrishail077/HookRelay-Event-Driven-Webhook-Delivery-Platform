package com.hookrelay.dto;

import com.fasterxml.jackson.databind.JsonNode;
import com.hookrelay.enums.EventType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record PublishEventRequest(
        @NotNull(message = "Event type is required")
        EventType eventType,

        @Size(max = 120, message = "Source must not exceed 120 characters")
        String source,

        @Size(max = 128, message = "Idempotency key must not exceed 128 characters")
        String idempotencyKey,

        @NotNull(message = "Event payload is required")
        JsonNode payload
) {
}
