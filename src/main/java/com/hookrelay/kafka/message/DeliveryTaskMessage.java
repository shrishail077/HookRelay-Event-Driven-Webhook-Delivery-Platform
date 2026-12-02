package com.hookrelay.kafka.message;

import java.util.UUID;

public record DeliveryTaskMessage(
        UUID deliveryId
) {
}
