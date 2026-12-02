package com.hookrelay.service.handler;

import com.fasterxml.jackson.databind.JsonNode;
import com.hookrelay.enums.EventType;
import java.util.EnumSet;
import java.util.Set;
import org.springframework.stereotype.Component;

@Component
public class OrderEventHandler implements EventHandler {

    @Override
    public Set<EventType> supportedTypes() {
        return EnumSet.of(EventType.ORDER_CREATED, EventType.ORDER_CANCELLED);
    }

    @Override
    public void validatePayload(EventType eventType, JsonNode payload) {
        if (payload == null || !payload.isObject() || payload.isEmpty()) {
            throw new IllegalArgumentException(eventType + " payload must be a non-empty JSON object");
        }
        if (!payload.hasNonNull("orderId")) {
            throw new IllegalArgumentException(eventType + " payload must include 'orderId'");
        }
    }
}
