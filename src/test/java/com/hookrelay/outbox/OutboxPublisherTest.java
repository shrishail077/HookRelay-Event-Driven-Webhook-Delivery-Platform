package com.hookrelay.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hookrelay.config.HookRelayProperties;
import com.hookrelay.entity.OutboxMessage;
import com.hookrelay.enums.EventType;
import com.hookrelay.enums.OutboxStatus;
import com.hookrelay.kafka.message.EventPublishedMessage;
import com.hookrelay.repository.OutboxMessageRepository;
import com.hookrelay.util.JsonUtils;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;

@ExtendWith(MockitoExtension.class)
class OutboxPublisherTest {

    @Mock
    private OutboxMessageRepository outboxRepository;

    @Mock
    private KafkaTemplate<String, Object> kafkaTemplate;

    private JsonUtils jsonUtils;
    private HookRelayProperties properties;
    private OutboxPublisher publisher;

    @BeforeEach
    void setUp() {
        ObjectMapper objectMapper = new ObjectMapper();
        objectMapper.findAndRegisterModules();
        jsonUtils = new JsonUtils(objectMapper);
        properties = new HookRelayProperties();
        properties.getOutbox().setMaxRetries(2);
        publisher = new OutboxPublisher(outboxRepository, kafkaTemplate, properties, jsonUtils);
    }

    @Test
    void publishPendingMessagesShouldMarkPublishedOnKafkaSuccess() {
        UUID eventId = UUID.randomUUID();
        OutboxMessage message = createOutboxMessage(eventId);

        when(outboxRepository.findByStatusOrderByCreatedAtAsc(eq(OutboxStatus.PENDING), any(Pageable.class)))
                .thenReturn(List.of(message));
        CompletableFuture<SendResult<String, Object>> future = CompletableFuture.completedFuture(null);
        when(kafkaTemplate.send(eq("hookrelay.events"), eq(eventId.toString()), any(EventPublishedMessage.class)))
                .thenReturn(future);

        publisher.publishPendingMessages();

        assertThat(message.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
        assertThat(message.getPublishedAt()).isNotNull();
        assertThat(message.getErrorMessage()).isNull();
        verify(outboxRepository).save(message);
    }

    @Test
    void publishSingleMessageShouldMarkFailedAfterMaxRetries() {
        UUID eventId = UUID.randomUUID();
        OutboxMessage message = createOutboxMessage(eventId);
        message.setRetryCount(1);

        CompletableFuture<SendResult<String, Object>> failedFuture = new CompletableFuture<>();
        failedFuture.completeExceptionally(new RuntimeException("Kafka broker unavailable"));
        when(kafkaTemplate.send(eq("hookrelay.events"), eq(eventId.toString()), any(EventPublishedMessage.class)))
                .thenReturn(failedFuture);

        publisher.publishSingleMessage(message);

        assertThat(message.getRetryCount()).isEqualTo(2);
        assertThat(message.getStatus()).isEqualTo(OutboxStatus.FAILED);
        assertThat(message.getErrorMessage()).contains("Kafka broker unavailable");
        verify(outboxRepository).save(message);
    }

    private OutboxMessage createOutboxMessage(UUID eventId) {
        EventPublishedMessage eventMsg = new EventPublishedMessage(
                eventId,
                EventType.ORDER_CREATED,
                "orders",
                "{\"orderId\":\"ORD-1\"}",
                Instant.now()
        );
        OutboxMessage message = new OutboxMessage();
        message.setId(UUID.randomUUID());
        message.setAggregateType("WEBHOOK_EVENT");
        message.setAggregateId(eventId);
        message.setEventType(EventType.ORDER_CREATED);
        message.setTopic("hookrelay.events");
        message.setPayload(jsonUtils.toJson(eventMsg));
        message.setStatus(OutboxStatus.PENDING);
        message.setRetryCount(0);
        return message;
    }
}
