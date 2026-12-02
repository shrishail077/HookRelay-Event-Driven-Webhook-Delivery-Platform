package com.hookrelay.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.hookrelay.config.HookRelayProperties;
import com.hookrelay.dto.DeliveryAttemptResponse;
import com.hookrelay.dto.WebhookDeliveryResponse;
import com.hookrelay.entity.DeliveryAttempt;
import com.hookrelay.entity.WebhookDelivery;
import com.hookrelay.entity.WebhookEndpoint;
import com.hookrelay.entity.WebhookEvent;
import com.hookrelay.enums.DeliveryStatus;
import com.hookrelay.enums.EventType;
import com.hookrelay.exception.InvalidDeliveryStateException;
import com.hookrelay.kafka.message.DeliveryTaskMessage;
import com.hookrelay.repository.DeliveryAttemptRepository;
import com.hookrelay.repository.WebhookDeliveryRepository;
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
class DeliveryServiceTest {

    @Mock
    private WebhookDeliveryRepository deliveryRepository;

    @Mock
    private DeliveryAttemptRepository attemptRepository;

    @Mock
    private KafkaTemplate<String, Object> kafkaTemplate;

    private DeliveryService deliveryService;

    @BeforeEach
    void setUp() {
        deliveryService = new DeliveryService(
                deliveryRepository,
                attemptRepository,
                kafkaTemplate,
                new HookRelayProperties()
        );
    }

    @Test
    void manualRetryShouldRequeueFailedDeliveryAndBumpMaxAttemptsIfExhausted() {
        WebhookDelivery delivery = buildDelivery(DeliveryStatus.FAILED, 5, 5);
        UUID deliveryId = delivery.getId();

        when(deliveryRepository.findDetailedById(deliveryId)).thenReturn(Optional.of(delivery));
        when(deliveryRepository.save(any(WebhookDelivery.class))).thenAnswer(inv -> inv.getArgument(0));
        when(kafkaTemplate.send(eq("hookrelay.deliveries"), eq(deliveryId.toString()), any(DeliveryTaskMessage.class)))
                .thenReturn(CompletableFuture.completedFuture(null));

        WebhookDeliveryResponse response = deliveryService.manualRetry(deliveryId);

        assertThat(response.status()).isEqualTo(DeliveryStatus.PENDING);
        assertThat(response.maxAttempts()).isEqualTo(6);
        assertThat(response.nextRetryAt()).isNull();
        verify(kafkaTemplate).send("hookrelay.deliveries", deliveryId.toString(), new DeliveryTaskMessage(deliveryId));
    }

    @Test
    void manualRetryShouldRejectDeliveredDelivery() {
        WebhookDelivery delivery = buildDelivery(DeliveryStatus.DELIVERED, 1, 5);
        when(deliveryRepository.findDetailedById(delivery.getId())).thenReturn(Optional.of(delivery));

        assertThatThrownBy(() -> deliveryService.manualRetry(delivery.getId()))
                .isInstanceOf(InvalidDeliveryStateException.class);
    }

    @Test
    void getAttemptsShouldReturnAttemptHistoryInOrder() {
        WebhookDelivery delivery = buildDelivery(DeliveryStatus.DELIVERED, 1, 5);
        DeliveryAttempt attempt = new DeliveryAttempt();
        attempt.setId(UUID.randomUUID());
        attempt.setDelivery(delivery);
        attempt.setEventId(delivery.getEvent().getId());
        attempt.setEndpointId(delivery.getEndpoint().getId());
        attempt.setAttemptNumber(1);
        attempt.setRequestTimestamp(Instant.now());
        attempt.setResponseTimestamp(Instant.now());
        attempt.setHttpStatusCode(200);
        attempt.setDurationMs(12L);
        attempt.setStatus(DeliveryStatus.DELIVERED);

        when(deliveryRepository.existsById(delivery.getId())).thenReturn(true);
        when(attemptRepository.findByDeliveryIdOrderByAttemptNumberAsc(delivery.getId()))
                .thenReturn(List.of(attempt));

        List<DeliveryAttemptResponse> attempts = deliveryService.getAttempts(delivery.getId());

        assertThat(attempts).hasSize(1);
        assertThat(attempts.get(0).attemptNumber()).isEqualTo(1);
        assertThat(attempts.get(0).httpStatusCode()).isEqualTo(200);
    }

    private WebhookDelivery buildDelivery(DeliveryStatus status, int attemptCount, int maxAttempts) {
        WebhookEvent event = new WebhookEvent();
        event.setId(UUID.randomUUID());
        event.setEventType(EventType.ORDER_CREATED);

        WebhookEndpoint endpoint = new WebhookEndpoint();
        endpoint.setId(UUID.randomUUID());
        endpoint.setName("Orders Hook");
        endpoint.setUrl("https://example.com/hook");

        WebhookDelivery delivery = new WebhookDelivery();
        delivery.setId(UUID.randomUUID());
        delivery.setEvent(event);
        delivery.setEndpoint(endpoint);
        delivery.setStatus(status);
        delivery.setAttemptCount(attemptCount);
        delivery.setMaxAttempts(maxAttempts);
        return delivery;
    }
}
