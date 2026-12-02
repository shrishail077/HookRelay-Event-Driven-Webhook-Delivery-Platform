package com.hookrelay.service;

import com.hookrelay.dto.PagedResponse;
import com.hookrelay.dto.WebhookEndpointCreateRequest;
import com.hookrelay.dto.WebhookEndpointResponse;
import com.hookrelay.dto.WebhookEndpointUpdateRequest;
import com.hookrelay.entity.WebhookEndpoint;
import com.hookrelay.enums.EventType;
import com.hookrelay.exception.ResourceNotFoundException;
import com.hookrelay.repository.WebhookEndpointRepository;
import com.hookrelay.security.HmacSigner;
import com.hookrelay.util.UrlValidator;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WebhookEndpointService {

    private final WebhookEndpointRepository endpointRepository;
    private final HmacSigner hmacSigner;

    public WebhookEndpointService(WebhookEndpointRepository endpointRepository, HmacSigner hmacSigner) {
        this.endpointRepository = endpointRepository;
        this.hmacSigner = hmacSigner;
    }

    @Transactional
    public WebhookEndpointResponse register(WebhookEndpointCreateRequest request) {
        UrlValidator.validateHttpUrl(request.url());

        WebhookEndpoint endpoint = new WebhookEndpoint();
        endpoint.setName(request.name().trim());
        endpoint.setUrl(request.url().trim());
        endpoint.setSubscribedEvents(request.subscribedEvents());
        endpoint.setSecretKey(resolveSecretKey(request.secretKey()));
        endpoint.setActive(true);

        WebhookEndpoint saved = endpointRepository.save(endpoint);
        return toResponse(saved, false);
    }

    @Transactional(readOnly = true)
    public PagedResponse<WebhookEndpointResponse> list(Boolean active, EventType eventType, Pageable pageable) {
        Page<WebhookEndpoint> page;
        if (eventType != null && active != null) {
            page = endpointRepository.findBySubscribedEventAndActive(eventType, active, pageable);
        } else if (eventType != null) {
            page = endpointRepository.findBySubscribedEvent(eventType, pageable);
        } else if (active != null) {
            page = endpointRepository.findByActive(active, pageable);
        } else {
            page = endpointRepository.findAll(pageable);
        }
        return PagedResponse.from(page.map(endpoint -> toResponse(endpoint, true)));
    }

    @Transactional(readOnly = true)
    public WebhookEndpointResponse getById(UUID id) {
        WebhookEndpoint endpoint = findEntityById(id);
        return toResponse(endpoint, true);
    }

    @Transactional
    public WebhookEndpointResponse update(UUID id, WebhookEndpointUpdateRequest request) {
        UrlValidator.validateHttpUrl(request.url());

        WebhookEndpoint endpoint = findEntityById(id);
        endpoint.setName(request.name().trim());
        endpoint.setUrl(request.url().trim());
        endpoint.setSubscribedEvents(request.subscribedEvents());
        if (request.active() != null) {
            endpoint.setActive(request.active());
        }

        WebhookEndpoint updated = endpointRepository.save(endpoint);
        return toResponse(updated, true);
    }

    @Transactional
    public void deactivate(UUID id) {
        WebhookEndpoint endpoint = findEntityById(id);
        endpoint.setActive(false);
        endpointRepository.save(endpoint);
    }

    private WebhookEndpoint findEntityById(UUID id) {
        return endpointRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Webhook endpoint not found: " + id));
    }

    private String resolveSecretKey(String providedSecret) {
        if (providedSecret != null && !providedSecret.isBlank()) {
            return providedSecret.trim();
        }
        return hmacSigner.generateSecretKey();
    }

    private WebhookEndpointResponse toResponse(WebhookEndpoint endpoint, boolean maskSecret) {
        String displayedSecret = maskSecret
                ? hmacSigner.maskSecret(endpoint.getSecretKey())
                : endpoint.getSecretKey();
        return new WebhookEndpointResponse(
                endpoint.getId(),
                endpoint.getName(),
                endpoint.getUrl(),
                displayedSecret,
                Set.copyOf(endpoint.getSubscribedEvents()),
                endpoint.isActive(),
                endpoint.getCreatedAt(),
                endpoint.getUpdatedAt()
        );
    }
}
