package com.hookrelay.kafka;

import com.hookrelay.delivery.DeliveryWorker;
import com.hookrelay.kafka.message.DeliveryTaskMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class DeliveryConsumer {

    private static final Logger log = LoggerFactory.getLogger(DeliveryConsumer.class);

    private final DeliveryWorker deliveryWorker;

    public DeliveryConsumer(DeliveryWorker deliveryWorker) {
        this.deliveryWorker = deliveryWorker;
    }

    @KafkaListener(
            topics = "${hookrelay.kafka.topics.deliveries}",
            groupId = "${spring.kafka.consumer.group-id}"
    )
    public void consumeDelivery(DeliveryTaskMessage message) {
        if (message == null || message.deliveryId() == null) {
            log.warn("Received invalid delivery task message from Kafka: {}", message);
            return;
        }
        deliveryWorker.submit(message.deliveryId());
    }
}
