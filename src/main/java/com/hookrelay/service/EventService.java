package com.hookrelay.service;

import com.hookrelay.config.HookRelayProperties;
import com.hookrelay.dto.PagedResponse;
import com.hookrelay.dto.PublishEventRequest;
import com.hookrelay.dto.WebhookEventResponse;
import com.hookrelay.entity.OutboxMessage;
import com.hookrelay.entity.WebhookEvent;
import com.hookrelay.enums.EventType;
import com.hookrelay.enums.OutboxStatus;
import com.hookrelay.exception.ResourceNotFoundException;
import com.hookrelay.kafka.message.EventPublishedMessage;
import com.hookrelay.repository.OutboxMessageRepository;
import com.hookrelay.repository.WebhookEventRepository;
import com.hookrelay.service.handler.EventHandlerRegistry;
import com.hookrelay.util.JsonUtils;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EventService {

    private static final String DEFAULT_SOURCE = "external-application";
    private static final String AGGREGATE_TYPE = "WEBHOOK_EVENT";

    private final WebhookEventRepository eventRepository;
    private final OutboxMessageRepository outboxRepository;
    private final EventHandlerRegistry eventHandlerRegistry;
    private final HookRelayProperties properties;
    private final JsonUtils jsonUtils;

    public EventService(WebhookEventRepository eventRepository,
                        OutboxMessageRepository outboxRepository,
                        EventHandlerRegistry eventHandlerRegistry,
                        HookRelayProperties properties,
                        JsonUtils jsonUtils) {
        this.eventRepository = eventRepository;
        this.outboxRepository = outboxRepository;
        this.eventHandlerRegistry = eventHandlerRegistry;
        this.properties = properties;
        this.jsonUtils = jsonUtils;
    }

    @Transactional
    public WebhookEventResponse publishEvent(PublishEventRequest request) {
        eventHandlerRegistry.validate(request.eventType(), request.payload());

        String normalizedKey = normalizeKey(request.idempotencyKey());
        if (normalizedKey != null) {
            Optional<WebhookEvent> existing = eventRepository.findByIdempotencyKey(normalizedKey);
            if (existing.isPresent()) {
                return toResponse(existing.get());
            }
        }

        String rawPayload = jsonUtils.toJson(request.payload());
        String source = (request.source() != null && !request.source().isBlank())
                ? request.source().trim()
                : DEFAULT_SOURCE;

        WebhookEvent event = new WebhookEvent();
        event.setEventType(request.eventType());
        event.setSource(source);
        event.setIdempotencyKey(normalizedKey);
        event.setPayload(rawPayload);

        WebhookEvent savedEvent;
        try {
            savedEvent = eventRepository.saveAndFlush(event);
        } catch (DataIntegrityViolationException ex) {
            if (normalizedKey != null) {
                return eventRepository.findByIdempotencyKey(normalizedKey)
                        .map(this::toResponse)
                        .orElseThrow(() -> ex);
            }
            throw ex;
        }

        EventPublishedMessage message = new EventPublishedMessage(
                savedEvent.getId(),
                savedEvent.getEventType(),
                savedEvent.getSource(),
                savedEvent.getPayload(),
                savedEvent.getCreatedAt()
        );

        OutboxMessage outbox = new OutboxMessage();
        outbox.setAggregateType(AGGREGATE_TYPE);
        outbox.setAggregateId(savedEvent.getId());
        outbox.setEventType(savedEvent.getEventType());
        outbox.setTopic(properties.getKafka().getTopics().getEvents());
        outbox.setPayload(jsonUtils.toJson(message));
        outbox.setStatus(OutboxStatus.PENDING);
        outbox.setRetryCount(0);
        outboxRepository.save(outbox);

        return toResponse(savedEvent);
    }

    @Transactional(readOnly = true)
    public PagedResponse<WebhookEventResponse> listEvents(EventType eventType, Pageable pageable) {
        Page<WebhookEvent> page = eventType != null
                ? eventRepository.findByEventType(eventType, pageable)
                : eventRepository.findAll(pageable);
        return PagedResponse.from(page.map(this::toResponse));
    }

    @Transactional(readOnly = true)
    public WebhookEventResponse getById(UUID id) {
        WebhookEvent event = eventRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Webhook event not found: " + id));
        return toResponse(event);
    }

    private String normalizeKey(String key) {
        return (key == null || key.isBlank()) ? null : key.trim();
    }

    private WebhookEventResponse toResponse(WebhookEvent event) {
        return new WebhookEventResponse(
                event.getId(),
                event.getEventType(),
                event.getSource(),
                event.getIdempotencyKey(),
                jsonUtils.parseJson(event.getPayload()),
                event.getCreatedAt()
        );
    }
}
