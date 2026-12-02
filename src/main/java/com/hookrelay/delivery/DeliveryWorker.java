package com.hookrelay.delivery;

import java.util.UUID;
import java.util.concurrent.Future;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;

@Component
public class DeliveryWorker {

    private static final Logger log = LoggerFactory.getLogger(DeliveryWorker.class);

    private final ThreadPoolTaskExecutor deliveryExecutor;
    private final DeliveryProcessor deliveryProcessor;

    public DeliveryWorker(@Qualifier("deliveryExecutor") ThreadPoolTaskExecutor deliveryExecutor,
                          DeliveryProcessor deliveryProcessor) {
        this.deliveryExecutor = deliveryExecutor;
        this.deliveryProcessor = deliveryProcessor;
    }

    public Future<?> submit(UUID deliveryId) {
        return deliveryExecutor.submit(() -> {
            try {
                deliveryProcessor.processDelivery(deliveryId);
            } catch (Exception ex) {
                log.error("Unexpected error while processing delivery {}", deliveryId, ex);
            }
        });
    }
}
