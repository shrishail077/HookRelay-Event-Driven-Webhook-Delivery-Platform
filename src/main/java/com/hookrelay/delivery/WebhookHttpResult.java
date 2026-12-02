package com.hookrelay.delivery;

import java.time.Instant;

public record WebhookHttpResult(
        boolean networkError,
        Integer httpStatusCode,
        String responseBody,
        String errorDescription,
        Instant requestTimestamp,
        Instant responseTimestamp,
        long durationMs
) {
}
