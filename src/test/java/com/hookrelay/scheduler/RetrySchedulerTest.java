package com.hookrelay.scheduler;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.hookrelay.config.HookRelayProperties;
import com.hookrelay.entity.WebhookDelivery;
import com.hookrelay.enums.DeliveryStatus;
import com.hookrelay.kafka.message.DeliveryTaskMessage;
import com.hookrelay.repository.WebhookDeliveryRepository;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;
import org.springframework.kafka.core.KafkaTemplate;

@ExtendWith(MockitoExtension.class)
class RetrySchedulerTest {

    @Mock
    private WebhookDeliveryRepository deliveryRepository;

    @Mock
    private KafkaTemplate<String, Object> kafkaTemplate;

    private RetryScheduler retryScheduler;

    @BeforeEach
    void setUp() {
        retryScheduler = new RetryScheduler(deliveryRepository, kafkaTemplate, new HookRelayProperties());
    }

    @Test
    void dispatchDueRetriesShouldPublishDueDeliveriesToKafka() {
        UUID deliveryId = UUID.randomUUID();
        WebhookDelivery delivery = new WebhookDelivery();
        delivery.setId(deliveryId);
        delivery.setStatus(DeliveryStatus.RETRY_SCHEDULED);

        when(deliveryRepository.findByStatusAndNextRetryAtLessThanEqualOrderByNextRetryAtAsc(
                eq(DeliveryStatus.RETRY_SCHEDULED), any(Instant.class), any(Pageable.class)))
                .thenReturn(List.of(delivery));
        when(kafkaTemplate.send(eq("hookrelay.deliveries"), eq(deliveryId.toString()), any(DeliveryTaskMessage.class)))
                .thenReturn(CompletableFuture.completedFuture(null));

        retryScheduler.dispatchDueRetries();

        verify(kafkaTemplate).send("hookrelay.deliveries", deliveryId.toString(), new DeliveryTaskMessage(deliveryId));
    }
}
