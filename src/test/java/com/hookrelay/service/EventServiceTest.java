package com.hookrelay.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.hookrelay.config.HookRelayProperties;
import com.hookrelay.dto.PublishEventRequest;
import com.hookrelay.dto.WebhookEventResponse;
import com.hookrelay.entity.OutboxMessage;
import com.hookrelay.entity.WebhookEvent;
import com.hookrelay.enums.EventType;
import com.hookrelay.enums.OutboxStatus;
import com.hookrelay.repository.OutboxMessageRepository;
import com.hookrelay.repository.WebhookEventRepository;
import com.hookrelay.service.handler.EventHandlerRegistry;
import com.hookrelay.service.handler.OrderEventHandler;
import com.hookrelay.service.handler.PaymentEventHandler;
import com.hookrelay.util.JsonUtils;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class EventServiceTest {

    @Mock
    private WebhookEventRepository eventRepository;

    @Mock
    private OutboxMessageRepository outboxRepository;

    private ObjectMapper objectMapper;
    private EventService eventService;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        objectMapper.findAndRegisterModules();
        EventHandlerRegistry registry = new EventHandlerRegistry(List.of(new OrderEventHandler(), new PaymentEventHandler()));
        HookRelayProperties properties = new HookRelayProperties();
        eventService = new EventService(eventRepository, outboxRepository, registry, properties, new JsonUtils(objectMapper));
    }

    @Test
    void publishEventShouldPersistEventAndOutboxMessage() {
        ObjectNode payload = objectMapper.createObjectNode().put("orderId", "ORD-101").put("amount", 99.5);
        UUID eventId = UUID.randomUUID();

        when(eventRepository.findByIdempotencyKey("idem-101")).thenReturn(Optional.empty());
        when(eventRepository.saveAndFlush(any(WebhookEvent.class))).thenAnswer(inv -> {
            WebhookEvent e = inv.getArgument(0);
            e.setId(eventId);
            return e;
        });

        WebhookEventResponse response = eventService.publishEvent(
                new PublishEventRequest(EventType.ORDER_CREATED, "order-service", "idem-101", payload)
        );

        assertThat(response.id()).isEqualTo(eventId);
        assertThat(response.eventType()).isEqualTo(EventType.ORDER_CREATED);
        assertThat(response.source()).isEqualTo("order-service");

        ArgumentCaptor<OutboxMessage> outboxCaptor = ArgumentCaptor.forClass(OutboxMessage.class);
        verify(outboxRepository).save(outboxCaptor.capture());
        OutboxMessage savedOutbox = outboxCaptor.getValue();
        assertThat(savedOutbox.getAggregateId()).isEqualTo(eventId);
        assertThat(savedOutbox.getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(savedOutbox.getTopic()).isEqualTo("hookrelay.events");
    }

    @Test
    void publishEventShouldReturnExistingEventForDuplicateIdempotencyKey() {
        ObjectNode payload = objectMapper.createObjectNode().put("orderId", "ORD-202");
        WebhookEvent existing = new WebhookEvent();
        existing.setId(UUID.randomUUID());
        existing.setEventType(EventType.ORDER_CREATED);
        existing.setSource("order-service");
        existing.setIdempotencyKey("dup-key");
        existing.setPayload("{\"orderId\":\"ORD-202\"}");

        when(eventRepository.findByIdempotencyKey("dup-key")).thenReturn(Optional.of(existing));

        WebhookEventResponse response = eventService.publishEvent(
                new PublishEventRequest(EventType.ORDER_CREATED, "order-service", "dup-key", payload)
        );

        assertThat(response.id()).isEqualTo(existing.getId());
        verify(eventRepository, never()).saveAndFlush(any());
        verify(outboxRepository, never()).save(any());
    }

    @Test
    void publishEventShouldRejectPayloadMissingRequiredFields() {
        ObjectNode invalidPayload = objectMapper.createObjectNode().put("amount", 50);

        assertThatThrownBy(() -> eventService.publishEvent(
                new PublishEventRequest(EventType.ORDER_CREATED, "order-service", null, invalidPayload)
        )).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("orderId");

        ObjectNode invalidPayment = objectMapper.createObjectNode().put("orderId", "ORD-1");
        assertThatThrownBy(() -> eventService.publishEvent(
                new PublishEventRequest(EventType.PAYMENT_COMPLETED, "payment-service", null, invalidPayment)
        )).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("paymentId");
    }
}
