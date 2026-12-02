package com.hookrelay.service.handler;

import com.fasterxml.jackson.databind.JsonNode;
import com.hookrelay.enums.EventType;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class EventHandlerRegistry {

    private final Map<EventType, EventHandler> handlers = new EnumMap<>(EventType.class);

    public EventHandlerRegistry(List<EventHandler> handlerList) {
        for (EventHandler handler : handlerList) {
            for (EventType type : handler.supportedTypes()) {
                handlers.put(type, handler);
            }
        }
    }

    public void validate(EventType eventType, JsonNode payload) {
        EventHandler handler = handlers.get(eventType);
        if (handler != null) {
            handler.validatePayload(eventType, payload);
            return;
        }
        if (payload == null || !payload.isObject()) {
            throw new IllegalArgumentException("Event payload must be a JSON object");
        }
    }
}
