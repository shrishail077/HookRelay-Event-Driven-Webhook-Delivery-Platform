package com.hookrelay.delivery;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.hookrelay.config.HookRelayProperties;
import com.hookrelay.entity.DeliveryAttempt;
import com.hookrelay.entity.WebhookDelivery;
import com.hookrelay.entity.WebhookEndpoint;
import com.hookrelay.entity.WebhookEvent;
import com.hookrelay.enums.DeliveryStatus;
import com.hookrelay.enums.EventType;
import com.hookrelay.repository.DeliveryAttemptRepository;
import com.hookrelay.repository.WebhookDeliveryRepository;
import com.hookrelay.retry.ExponentialBackoffRetryStrategy;
import com.hookrelay.retry.HttpErrorClassifier;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DeliveryStateServiceTest {

    @Mock
    private WebhookDeliveryRepository deliveryRepository;

    @Mock
    private DeliveryAttemptRepository attemptRepository;

    private DeliveryStateService stateService;

    @BeforeEach
    void setUp() {
        HookRelayProperties properties = new HookRelayProperties();
        stateService = new DeliveryStateService(
                deliveryRepository,
                attemptRepository,
                new HttpErrorClassifier(),
                new ExponentialBackoffRetryStrategy(properties)
        );
    }

    @Test
    void recordOutcomeShouldMarkDeliveredOn2xx() {
        WebhookDelivery delivery = buildProcessingDelivery(0, 5);
        when(deliveryRepository.findById(delivery.getId())).thenReturn(Optional.of(delivery));

        Instant now = Instant.now();
        WebhookHttpResult result = new WebhookHttpResult(false, 200, "{\"ok\":true}", null, now, now.plusMillis(25), 25L);

        DeliveryStatus status = stateService.recordOutcome(toWorkItem(delivery), result);

        assertThat(status).isEqualTo(DeliveryStatus.DELIVERED);
        assertThat(delivery.getStatus()).isEqualTo(DeliveryStatus.DELIVERED);
        assertThat(delivery.getAttemptCount()).isEqualTo(1);
        assertThat(delivery.getDeliveredAt()).isNotNull();
        assertThat(delivery.getNextRetryAt()).isNull();

        ArgumentCaptor<DeliveryAttempt> attemptCaptor = ArgumentCaptor.forClass(DeliveryAttempt.class);
        verify(attemptRepository).save(attemptCaptor.capture());
        assertThat(attemptCaptor.getValue().getAttemptNumber()).isEqualTo(1);
        assertThat(attemptCaptor.getValue().getHttpStatusCode()).isEqualTo(200);
    }

    @Test
    void recordOutcomeShouldScheduleRetryOn5xxBelowMaxAttempts() {
        WebhookDelivery delivery = buildProcessingDelivery(0, 3);
        when(deliveryRepository.findById(delivery.getId())).thenReturn(Optional.of(delivery));

        Instant now = Instant.now();
        WebhookHttpResult result = new WebhookHttpResult(false, 503, "Service Unavailable", "Endpoint returned HTTP status 503", now, now.plusMillis(40), 40L);

        DeliveryStatus status = stateService.recordOutcome(toWorkItem(delivery), result);

        assertThat(status).isEqualTo(DeliveryStatus.RETRY_SCHEDULED);
        assertThat(delivery.getNextRetryAt()).isNotNull();
        assertThat(delivery.getAttemptCount()).isEqualTo(1);
    }

    @Test
    void recordOutcomeShouldFailOnPermanent4xxError() {
        WebhookDelivery delivery = buildProcessingDelivery(0, 3);
        when(deliveryRepository.findById(delivery.getId())).thenReturn(Optional.of(delivery));

        Instant now = Instant.now();
        WebhookHttpResult result = new WebhookHttpResult(false, 400, "Bad Request", "Endpoint returned HTTP status 400", now, now.plusMillis(15), 15L);

        DeliveryStatus status = stateService.recordOutcome(toWorkItem(delivery), result);

        assertThat(status).isEqualTo(DeliveryStatus.FAILED);
        assertThat(delivery.getNextRetryAt()).isNull();
    }

    @Test
    void recordOutcomeShouldFailWhenMaxAttemptsReached() {
        WebhookDelivery delivery = buildProcessingDelivery(2, 3);
        when(deliveryRepository.findById(delivery.getId())).thenReturn(Optional.of(delivery));

        Instant now = Instant.now();
        WebhookHttpResult result = new WebhookHttpResult(true, null, null, "Connection refused", now, now.plusMillis(100), 100L);

        DeliveryStatus status = stateService.recordOutcome(toWorkItem(delivery), result);

        assertThat(status).isEqualTo(DeliveryStatus.FAILED);
        assertThat(delivery.getAttemptCount()).isEqualTo(3);
        assertThat(delivery.getNextRetryAt()).isNull();
        verify(deliveryRepository).save(any(WebhookDelivery.class));
    }

    private WebhookDelivery buildProcessingDelivery(int attemptCount, int maxAttempts) {
        WebhookEvent event = new WebhookEvent();
        event.setId(UUID.randomUUID());
        event.setEventType(EventType.ORDER_CREATED);
        event.setPayload("{\"orderId\":\"ORD-1\"}");

        WebhookEndpoint endpoint = new WebhookEndpoint();
        endpoint.setId(UUID.randomUUID());
        endpoint.setUrl("https://example.com/hook");
        endpoint.setSecretKey("whsec_secret_123456");
        endpoint.setActive(true);

        WebhookDelivery delivery = new WebhookDelivery();
        delivery.setId(UUID.randomUUID());
        delivery.setEvent(event);
        delivery.setEndpoint(endpoint);
        delivery.setStatus(DeliveryStatus.PROCESSING);
        delivery.setAttemptCount(attemptCount);
        delivery.setMaxAttempts(maxAttempts);
        return delivery;
    }

    private DeliveryWorkItem toWorkItem(WebhookDelivery d) {
        return new DeliveryWorkItem(
                d.getId(),
                d.getEvent().getId(),
                d.getEvent().getEventType(),
                d.getEvent().getPayload(),
                d.getEndpoint().getId(),
                d.getEndpoint().getUrl(),
                d.getEndpoint().getSecretKey(),
                d.getEndpoint().isActive(),
                d.getAttemptCount(),
                d.getMaxAttempts()
        );
    }
}
