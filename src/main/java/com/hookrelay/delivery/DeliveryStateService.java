package com.hookrelay.delivery;

import com.hookrelay.entity.DeliveryAttempt;
import com.hookrelay.entity.WebhookDelivery;
import com.hookrelay.enums.DeliveryStatus;
import com.hookrelay.repository.DeliveryAttemptRepository;
import com.hookrelay.repository.WebhookDeliveryRepository;
import com.hookrelay.retry.HttpErrorClassifier;
import com.hookrelay.retry.RetryBackoffStrategy;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DeliveryStateService {

    private static final int MAX_ERROR_LENGTH = 2000;

    private final WebhookDeliveryRepository deliveryRepository;
    private final DeliveryAttemptRepository attemptRepository;
    private final HttpErrorClassifier errorClassifier;
    private final RetryBackoffStrategy retryBackoffStrategy;

    public DeliveryStateService(WebhookDeliveryRepository deliveryRepository,
                                DeliveryAttemptRepository attemptRepository,
                                HttpErrorClassifier errorClassifier,
                                RetryBackoffStrategy retryBackoffStrategy) {
        this.deliveryRepository = deliveryRepository;
        this.attemptRepository = attemptRepository;
        this.errorClassifier = errorClassifier;
        this.retryBackoffStrategy = retryBackoffStrategy;
    }

    @Transactional
    public Optional<DeliveryWorkItem> claimForProcessing(UUID deliveryId) {
        int updated = deliveryRepository.claimForProcessing(
                deliveryId,
                List.of(DeliveryStatus.PENDING, DeliveryStatus.RETRY_SCHEDULED),
                DeliveryStatus.PROCESSING,
                Instant.now()
        );
        if (updated == 0) {
            return Optional.empty();
        }

        return deliveryRepository.findDetailedById(deliveryId)
                .map(d -> new DeliveryWorkItem(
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
                ));
    }

    @Transactional
    public void failInactiveEndpoint(UUID deliveryId) {
        WebhookDelivery delivery = deliveryRepository.findById(deliveryId).orElse(null);
        if (delivery == null || delivery.getStatus() != DeliveryStatus.PROCESSING) {
            return;
        }
        delivery.transitionTo(DeliveryStatus.FAILED);
        delivery.setNextRetryAt(null);
        delivery.setLastError("Webhook endpoint is inactive");
        deliveryRepository.save(delivery);
    }

    @Transactional
    public DeliveryStatus recordOutcome(DeliveryWorkItem workItem, WebhookHttpResult result) {
        WebhookDelivery delivery = deliveryRepository.findById(workItem.deliveryId())
                .orElseThrow(() -> new IllegalStateException("Delivery disappeared: " + workItem.deliveryId()));

        int attemptNumber = delivery.getAttemptCount() + 1;
        DeliveryStatus targetStatus = resolveNextStatus(delivery, attemptNumber, result);

        DeliveryAttempt attempt = new DeliveryAttempt();
        attempt.setDelivery(delivery);
        attempt.setEventId(workItem.eventId());
        attempt.setEndpointId(workItem.endpointId());
        attempt.setAttemptNumber(attemptNumber);
        attempt.setRequestTimestamp(result.requestTimestamp());
        attempt.setResponseTimestamp(result.responseTimestamp());
        attempt.setHttpStatusCode(result.httpStatusCode());
        attempt.setResponseBody(result.responseBody());
        attempt.setErrorDescription(truncate(result.errorDescription()));
        attempt.setDurationMs(result.durationMs());
        attempt.setStatus(targetStatus);
        attemptRepository.save(attempt);

        delivery.setAttemptCount(attemptNumber);
        delivery.setLastHttpStatus(result.httpStatusCode());
        delivery.setLastError(truncate(result.errorDescription()));
        delivery.transitionTo(targetStatus);

        if (targetStatus == DeliveryStatus.DELIVERED) {
            delivery.setDeliveredAt(result.responseTimestamp() != null ? result.responseTimestamp() : Instant.now());
            delivery.setNextRetryAt(null);
        } else if (targetStatus == DeliveryStatus.RETRY_SCHEDULED) {
            delivery.setNextRetryAt(retryBackoffStrategy.calculateNextRetryAt(attemptNumber, Instant.now()));
        } else {
            delivery.setNextRetryAt(null);
        }

        deliveryRepository.save(delivery);
        return targetStatus;
    }

    private DeliveryStatus resolveNextStatus(WebhookDelivery delivery, int attemptNumber, WebhookHttpResult result) {
        if (!result.networkError() && errorClassifier.isSuccess(result.httpStatusCode())) {
            return DeliveryStatus.DELIVERED;
        }
        boolean retryable = errorClassifier.isRetryable(result.networkError(), result.httpStatusCode());
        if (retryable && attemptNumber < delivery.getMaxAttempts()) {
            return DeliveryStatus.RETRY_SCHEDULED;
        }
        return DeliveryStatus.FAILED;
    }

    private String truncate(String value) {
        if (value == null || value.length() <= MAX_ERROR_LENGTH) {
            return value;
        }
        return value.substring(0, MAX_ERROR_LENGTH);
    }
}
