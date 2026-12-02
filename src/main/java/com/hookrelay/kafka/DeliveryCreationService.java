package com.hookrelay.kafka;

import com.hookrelay.config.HookRelayProperties;
import com.hookrelay.entity.WebhookDelivery;
import com.hookrelay.entity.WebhookEndpoint;
import com.hookrelay.entity.WebhookEvent;
import com.hookrelay.enums.DeliveryStatus;
import com.hookrelay.repository.WebhookDeliveryRepository;
import com.hookrelay.repository.WebhookEndpointRepository;
import com.hookrelay.repository.WebhookEventRepository;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DeliveryCreationService {

    private static final Logger log = LoggerFactory.getLogger(DeliveryCreationService.class);

    private final WebhookEventRepository eventRepository;
    private final WebhookEndpointRepository endpointRepository;
    private final WebhookDeliveryRepository deliveryRepository;
    private final HookRelayProperties properties;

    public DeliveryCreationService(WebhookEventRepository eventRepository,
                                   WebhookEndpointRepository endpointRepository,
                                   WebhookDeliveryRepository deliveryRepository,
                                   HookRelayProperties properties) {
        this.eventRepository = eventRepository;
        this.endpointRepository = endpointRepository;
        this.deliveryRepository = deliveryRepository;
        this.properties = properties;
    }

    @Transactional
    public Optional<UUID> createDeliveryIfAbsent(UUID eventId, UUID endpointId) {
        if (deliveryRepository.existsByEventIdAndEndpointId(eventId, endpointId)) {
            return Optional.empty();
        }
        WebhookEvent event = eventRepository.findById(eventId).orElse(null);
        WebhookEndpoint endpoint = endpointRepository.findById(endpointId).orElse(null);
        if (event == null || endpoint == null || !endpoint.isActive()) {
            return Optional.empty();
        }

        WebhookDelivery delivery = new WebhookDelivery();
        delivery.setEvent(event);
        delivery.setEndpoint(endpoint);
        delivery.setStatus(DeliveryStatus.PENDING);
        delivery.setAttemptCount(0);
        delivery.setMaxAttempts(properties.getRetry().getMaxAttempts());

        try {
            WebhookDelivery saved = deliveryRepository.saveAndFlush(delivery);
            return Optional.of(saved.getId());
        } catch (DataIntegrityViolationException ex) {
            log.debug("Duplicate delivery skipped for event {} and endpoint {}", eventId, endpointId);
            return Optional.empty();
        }
    }
}
