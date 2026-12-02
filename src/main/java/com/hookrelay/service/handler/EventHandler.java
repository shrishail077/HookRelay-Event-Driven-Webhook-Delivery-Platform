package com.hookrelay.service.handler;

import com.fasterxml.jackson.databind.JsonNode;
import com.hookrelay.enums.EventType;
import java.util.Set;

public interface EventHandler {

    Set<EventType> supportedTypes();

    void validatePayload(EventType eventType, JsonNode payload);
}
