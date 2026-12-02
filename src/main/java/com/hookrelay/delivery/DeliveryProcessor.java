package com.hookrelay.delivery;

import com.hookrelay.enums.DeliveryStatus;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class DeliveryProcessor {

    private static final Logger log = LoggerFactory.getLogger(DeliveryProcessor.class);

    private final DeliveryStateService deliveryStateService;
    private final WebhookHttpClient webhookHttpClient;

    public DeliveryProcessor(DeliveryStateService deliveryStateService, WebhookHttpClient webhookHttpClient) {
        this.deliveryStateService = deliveryStateService;
        this.webhookHttpClient = webhookHttpClient;
    }

    public void processDelivery(UUID deliveryId) {
        Optional<DeliveryWorkItem> claimed = deliveryStateService.claimForProcessing(deliveryId);
        if (claimed.isEmpty()) {
            log.debug("Delivery {} could not be claimed (already processed or in-flight)", deliveryId);
            return;
        }

        DeliveryWorkItem workItem = claimed.get();
        if (!workItem.endpointActive()) {
            deliveryStateService.failInactiveEndpoint(deliveryId);
            log.info("Marked delivery {} as FAILED because endpoint {} is inactive",
                    deliveryId, workItem.endpointId());
            return;
        }

        WebhookHttpResult result = webhookHttpClient.send(workItem);
        DeliveryStatus finalStatus = deliveryStateService.recordOutcome(workItem, result);
        log.info("Processed delivery {} (attempt {}/{}) -> status={}, httpStatus={}",
                deliveryId,
                workItem.attemptCount() + 1,
                workItem.maxAttempts(),
                finalStatus,
                result.httpStatusCode());
    }
}
