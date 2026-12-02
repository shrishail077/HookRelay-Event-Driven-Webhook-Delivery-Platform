package com.hookrelay.kafka;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.hookrelay.config.HookRelayProperties;
import com.hookrelay.entity.WebhookEndpoint;
import com.hookrelay.enums.EventType;
import com.hookrelay.kafka.message.DeliveryTaskMessage;
import com.hookrelay.kafka.message.EventPublishedMessage;
import com.hookrelay.repository.WebhookEndpointRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaTemplate;

@ExtendWith(MockitoExtension.class)
class EventConsumerTest {

    @Mock
    private WebhookEndpointRepository endpointRepository;

    @Mock
    private DeliveryCreationService deliveryCreationService;

    @Mock
    private KafkaTemplate<String, Object> kafkaTemplate;

    private EventConsumer eventConsumer;

    @BeforeEach
    void setUp() {
        eventConsumer = new EventConsumer(
                endpointRepository,
                deliveryCreationService,
                kafkaTemplate,
                new HookRelayProperties()
        );
    }

    @Test
    void consumeEventShouldCreateDeliveriesAndPublishOnlyNewOnes() {
        UUID eventId = UUID.randomUUID();
        UUID ep1Id = UUID.randomUUID();
        UUID ep2Id = UUID.randomUUID();
        UUID delivery1Id = UUID.randomUUID();

        WebhookEndpoint ep1 = new WebhookEndpoint();
        ep1.setId(ep1Id);
        WebhookEndpoint ep2 = new WebhookEndpoint();
        ep2.setId(ep2Id);

        when(endpointRepository.findActiveBySubscribedEvent(EventType.ORDER_CREATED))
                .thenReturn(List.of(ep1, ep2));
        when(deliveryCreationService.createDeliveryIfAbsent(eventId, ep1Id))
                .thenReturn(Optional.of(delivery1Id));
        when(deliveryCreationService.createDeliveryIfAbsent(eventId, ep2Id))
                .thenReturn(Optional.empty());
        when(kafkaTemplate.send(eq("hookrelay.deliveries"), eq(delivery1Id.toString()), any(DeliveryTaskMessage.class)))
                .thenReturn(CompletableFuture.completedFuture(null));

        eventConsumer.consumeEvent(new EventPublishedMessage(
                eventId, EventType.ORDER_CREATED, "orders", "{\"orderId\":\"ORD-1\"}", Instant.now()
        ));

        verify(kafkaTemplate).send("hookrelay.deliveries", delivery1Id.toString(), new DeliveryTaskMessage(delivery1Id));
        verify(kafkaTemplate, never()).send(eq("hookrelay.deliveries"), eq(ep2Id.toString()), any());
    }
}
