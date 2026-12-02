package com.hookrelay.scheduler;

import com.hookrelay.config.HookRelayProperties;
import com.hookrelay.entity.WebhookDelivery;
import com.hookrelay.enums.DeliveryStatus;
import com.hookrelay.kafka.message.DeliveryTaskMessage;
import com.hookrelay.repository.WebhookDeliveryRepository;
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
public class RetryScheduler {

    private static final Logger log = LoggerFactory.getLogger(RetryScheduler.class);

    private final WebhookDeliveryRepository deliveryRepository;
    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final HookRelayProperties properties;

    public RetryScheduler(WebhookDeliveryRepository deliveryRepository,
                          KafkaTemplate<String, Object> kafkaTemplate,
                          HookRelayProperties properties) {
        this.deliveryRepository = deliveryRepository;
        this.kafkaTemplate = kafkaTemplate;
        this.properties = properties;
    }

    @Scheduled(fixedDelayString = "${hookrelay.retry.poll-interval-ms:5000}")
    public void dispatchDueRetries() {
        int batchSize = properties.getRetry().getBatchSize();
        List<WebhookDelivery> dueDeliveries = deliveryRepository
                .findByStatusAndNextRetryAtLessThanEqualOrderByNextRetryAtAsc(
                        DeliveryStatus.RETRY_SCHEDULED,
                        Instant.now(),
                        PageRequest.of(0, batchSize)
                );

        if (dueDeliveries.isEmpty()) {
            return;
        }

        String deliveriesTopic = properties.getKafka().getTopics().getDeliveries();
        for (WebhookDelivery delivery : dueDeliveries) {
            try {
                kafkaTemplate.send(deliveriesTopic, delivery.getId().toString(),
                        new DeliveryTaskMessage(delivery.getId()))
                        .get(5, TimeUnit.SECONDS);
                log.debug("Re-queued retry delivery {} (attempt {}/{})",
                        delivery.getId(), delivery.getAttemptCount(), delivery.getMaxAttempts());
            } catch (Exception ex) {
                if (ex instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }
                log.warn("Failed to re-queue retry delivery {} to Kafka", delivery.getId(), ex);
            }
        }
    }
}
