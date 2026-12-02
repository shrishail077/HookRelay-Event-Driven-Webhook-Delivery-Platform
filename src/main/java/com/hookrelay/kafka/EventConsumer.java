package com.hookrelay.kafka;

import com.hookrelay.config.HookRelayProperties;
import com.hookrelay.entity.WebhookEndpoint;
import com.hookrelay.kafka.message.DeliveryTaskMessage;
import com.hookrelay.kafka.message.EventPublishedMessage;
import com.hookrelay.repository.WebhookEndpointRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

@Component
public class EventConsumer {

    private static final Logger log = LoggerFactory.getLogger(EventConsumer.class);

    private final WebhookEndpointRepository endpointRepository;
    private final DeliveryCreationService deliveryCreationService;
    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final HookRelayProperties properties;

    public EventConsumer(WebhookEndpointRepository endpointRepository,
                         DeliveryCreationService deliveryCreationService,
                         KafkaTemplate<String, Object> kafkaTemplate,
                         HookRelayProperties properties) {
        this.endpointRepository = endpointRepository;
        this.deliveryCreationService = deliveryCreationService;
        this.kafkaTemplate = kafkaTemplate;
        this.properties = properties;
    }

    @KafkaListener(
            topics = "${hookrelay.kafka.topics.events}",
            groupId = "${spring.kafka.consumer.group-id}"
    )
    public void consumeEvent(EventPublishedMessage message) {
        if (message == null || message.eventId() == null || message.eventType() == null) {
            log.warn("Received invalid event message from Kafka: {}", message);
            return;
        }

        List<WebhookEndpoint> matchingEndpoints =
                endpointRepository.findActiveBySubscribedEvent(message.eventType());

        if (matchingEndpoints.isEmpty()) {
            log.debug("No active webhook endpoints subscribed to {} for event {}",
                    message.eventType(), message.eventId());
            return;
        }

        String deliveriesTopic = properties.getKafka().getTopics().getDeliveries();
        for (WebhookEndpoint endpoint : matchingEndpoints) {
            Optional<UUID> createdDeliveryId =
                    deliveryCreationService.createDeliveryIfAbsent(message.eventId(), endpoint.getId());

            createdDeliveryId.ifPresent(deliveryId -> publishDeliveryTask(deliveriesTopic, deliveryId));
        }
    }

    private void publishDeliveryTask(String topic, UUID deliveryId) {
        try {
            kafkaTemplate.send(topic, deliveryId.toString(), new DeliveryTaskMessage(deliveryId))
                    .get(5, TimeUnit.SECONDS);
            log.debug("Queued delivery {} onto topic {}", deliveryId, topic);
        } catch (Exception ex) {
            if (ex instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            throw new IllegalStateException("Failed to publish delivery task " + deliveryId + " to Kafka", ex);
        }
    }
}
