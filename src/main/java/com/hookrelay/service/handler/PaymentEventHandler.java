package com.hookrelay.service.handler;

import com.fasterxml.jackson.databind.JsonNode;
import com.hookrelay.enums.EventType;
import java.util.EnumSet;
import java.util.Set;
import org.springframework.stereotype.Component;

@Component
public class PaymentEventHandler implements EventHandler {

    @Override
    public Set<EventType> supportedTypes() {
        return EnumSet.of(EventType.PAYMENT_COMPLETED, EventType.PAYMENT_FAILED);
    }

    @Override
    public void validatePayload(EventType eventType, JsonNode payload) {
        if (payload == null || !payload.isObject() || payload.isEmpty()) {
            throw new IllegalArgumentException(eventType + " payload must be a non-empty JSON object");
        }
        if (!payload.hasNonNull("paymentId")) {
            throw new IllegalArgumentException(eventType + " payload must include 'paymentId'");
        }
    }
}
