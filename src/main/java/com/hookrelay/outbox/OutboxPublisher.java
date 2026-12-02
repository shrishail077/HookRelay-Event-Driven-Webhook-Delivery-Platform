package com.hookrelay.outbox;

import com.hookrelay.config.HookRelayProperties;
import com.hookrelay.entity.OutboxMessage;
import com.hookrelay.enums.OutboxStatus;
import com.hookrelay.kafka.message.EventPublishedMessage;
import com.hookrelay.repository.OutboxMessageRepository;
import com.hookrelay.util.JsonUtils;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class OutboxPublisher {

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);
    private static final int MAX_ERROR_LENGTH = 1000;

    private final OutboxMessageRepository outboxRepository;
    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final HookRelayProperties properties;
    private final JsonUtils jsonUtils;

    public OutboxPublisher(OutboxMessageRepository outboxRepository,
                           KafkaTemplate<String, Object> kafkaTemplate,
                           HookRelayProperties properties,
                           JsonUtils jsonUtils) {
        this.outboxRepository = outboxRepository;
        this.kafkaTemplate = kafkaTemplate;
        this.properties = properties;
        this.jsonUtils = jsonUtils;
    }

    @Scheduled(fixedDelayString = "${hookrelay.outbox.poll-interval-ms:2000}")
    public void publishPendingMessages() {
        int batchSize = properties.getOutbox().getBatchSize();
        List<OutboxMessage> pending = outboxRepository.findByStatusOrderByCreatedAtAsc(
                OutboxStatus.PENDING, PageRequest.of(0, batchSize));

        for (OutboxMessage message : pending) {
            publishSingleMessage(message);
        }
    }

    public void publishSingleMessage(OutboxMessage message) {
        try {
            EventPublishedMessage payload = jsonUtils.fromJson(message.getPayload(), EventPublishedMessage.class);
            kafkaTemplate.send(message.getTopic(), message.getAggregateId().toString(), payload)
                    .get(5, TimeUnit.SECONDS);

            message.setStatus(OutboxStatus.PUBLISHED);
            message.setPublishedAt(Instant.now());
            message.setErrorMessage(null);
            outboxRepository.save(message);
            log.debug("Published outbox message {} for event {}", message.getId(), message.getAggregateId());
        } catch (Exception ex) {
            if (ex instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            int attempts = message.getRetryCount() + 1;
            message.setRetryCount(attempts);
            message.setErrorMessage(truncate(ex.getMessage()));
            if (attempts >= properties.getOutbox().getMaxRetries()) {
                message.setStatus(OutboxStatus.FAILED);
                log.error("Outbox message {} permanently failed after {} attempts", message.getId(), attempts, ex);
            } else {
                log.warn("Failed to publish outbox message {} (attempt {}), will retry",
                        message.getId(), attempts, ex);
            }
            outboxRepository.save(message);
        }
    }

    private String truncate(String value) {
        if (value == null) {
            return "Unknown Kafka publish error";
        }
        return value.length() > MAX_ERROR_LENGTH ? value.substring(0, MAX_ERROR_LENGTH) : value;
    }
}
