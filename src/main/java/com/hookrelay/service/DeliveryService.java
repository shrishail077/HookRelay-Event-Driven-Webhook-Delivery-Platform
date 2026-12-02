package com.hookrelay.service;

import com.hookrelay.config.HookRelayProperties;
import com.hookrelay.dto.DeliveryAttemptResponse;
import com.hookrelay.dto.PagedResponse;
import com.hookrelay.dto.WebhookDeliveryResponse;
import com.hookrelay.entity.DeliveryAttempt;
import com.hookrelay.entity.WebhookDelivery;
import com.hookrelay.enums.DeliveryStatus;
import com.hookrelay.enums.EventType;
import com.hookrelay.exception.InvalidDeliveryStateException;
import com.hookrelay.exception.ResourceNotFoundException;
import com.hookrelay.kafka.message.DeliveryTaskMessage;
import com.hookrelay.repository.DeliveryAttemptRepository;
import com.hookrelay.repository.WebhookDeliveryRepository;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class DeliveryService {

    private final WebhookDeliveryRepository deliveryRepository;
    private final DeliveryAttemptRepository attemptRepository;
    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final HookRelayProperties properties;

    public DeliveryService(WebhookDeliveryRepository deliveryRepository,
                           DeliveryAttemptRepository attemptRepository,
                           KafkaTemplate<String, Object> kafkaTemplate,
                           HookRelayProperties properties) {
        this.deliveryRepository = deliveryRepository;
        this.attemptRepository = attemptRepository;
        this.kafkaTemplate = kafkaTemplate;
        this.properties = properties;
    }

    @Transactional(readOnly = true)
    public PagedResponse<WebhookDeliveryResponse> listDeliveries(DeliveryStatus status,
                                                                 EventType eventType,
                                                                 UUID endpointId,
                                                                 UUID eventId,
                                                                 Pageable pageable) {
        Specification<WebhookDelivery> spec = (root, query, cb) -> {
            if (Long.class != query.getResultType() && long.class != query.getResultType()) {
                root.fetch("event", JoinType.INNER);
                root.fetch("endpoint", JoinType.INNER);
            }
            List<Predicate> predicates = new ArrayList<>();
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (eventType != null) {
                predicates.add(cb.equal(root.get("event").get("eventType"), eventType));
            }
            if (endpointId != null) {
                predicates.add(cb.equal(root.get("endpoint").get("id"), endpointId));
            }
            if (eventId != null) {
                predicates.add(cb.equal(root.get("event").get("id"), eventId));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };

        Page<WebhookDelivery> page = deliveryRepository.findAll(spec, pageable);
        return PagedResponse.from(page.map(this::toDeliveryResponse));
    }

    @Transactional(readOnly = true)
    public WebhookDeliveryResponse getById(UUID id) {
        WebhookDelivery delivery = deliveryRepository.findDetailedById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Webhook delivery not found: " + id));
        return toDeliveryResponse(delivery);
    }

    @Transactional(readOnly = true)
    public List<DeliveryAttemptResponse> getAttempts(UUID deliveryId) {
        if (!deliveryRepository.existsById(deliveryId)) {
            throw new ResourceNotFoundException("Webhook delivery not found: " + deliveryId);
        }
        return attemptRepository.findByDeliveryIdOrderByAttemptNumberAsc(deliveryId)
                .stream()
                .map(this::toAttemptResponse)
                .toList();
    }

    @Transactional
    public WebhookDeliveryResponse manualRetry(UUID deliveryId) {
        WebhookDelivery delivery = deliveryRepository.findDetailedById(deliveryId)
                .orElseThrow(() -> new ResourceNotFoundException("Webhook delivery not found: " + deliveryId));

        if (!delivery.getStatus().isManuallyRetryable()) {
            throw new InvalidDeliveryStateException(
                    "Delivery " + deliveryId + " cannot be retried in status " + delivery.getStatus()
            );
        }

        if (delivery.getAttemptCount() >= delivery.getMaxAttempts()) {
            delivery.setMaxAttempts(delivery.getAttemptCount() + 1);
        }
        delivery.transitionTo(DeliveryStatus.PENDING);
        delivery.setNextRetryAt(null);
        WebhookDelivery saved = deliveryRepository.save(delivery);

        publishAfterCommit(saved.getId());
        return toDeliveryResponse(saved);
    }

    private void publishAfterCommit(UUID deliveryId) {
        Runnable sendTask = () -> sendRetryMessage(deliveryId);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    sendTask.run();
                }
            });
        } else {
            sendTask.run();
        }
    }

    private void sendRetryMessage(UUID deliveryId) {
        String topic = properties.getKafka().getTopics().getDeliveries();
        try {
            kafkaTemplate.send(topic, deliveryId.toString(), new DeliveryTaskMessage(deliveryId))
                    .get(5, TimeUnit.SECONDS);
        } catch (Exception ex) {
            if (ex instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            throw new IllegalStateException("Failed to enqueue manual retry for delivery " + deliveryId, ex);
        }
    }

    private WebhookDeliveryResponse toDeliveryResponse(WebhookDelivery delivery) {
        return new WebhookDeliveryResponse(
                delivery.getId(),
                delivery.getEvent().getId(),
                delivery.getEvent().getEventType(),
                delivery.getEndpoint().getId(),
                delivery.getEndpoint().getName(),
                delivery.getEndpoint().getUrl(),
                delivery.getStatus(),
                delivery.getAttemptCount(),
                delivery.getMaxAttempts(),
                delivery.getNextRetryAt(),
                delivery.getLastHttpStatus(),
                delivery.getLastError(),
                delivery.getDeliveredAt(),
                delivery.getCreatedAt(),
                delivery.getUpdatedAt()
        );
    }

    private DeliveryAttemptResponse toAttemptResponse(DeliveryAttempt attempt) {
        return new DeliveryAttemptResponse(
                attempt.getId(),
                attempt.getDelivery().getId(),
                attempt.getEventId(),
                attempt.getEndpointId(),
                attempt.getAttemptNumber(),
                attempt.getRequestTimestamp(),
                attempt.getResponseTimestamp(),
                attempt.getHttpStatusCode(),
                attempt.getResponseBody(),
                attempt.getErrorDescription(),
                attempt.getDurationMs(),
                attempt.getStatus()
        );
    }
}
