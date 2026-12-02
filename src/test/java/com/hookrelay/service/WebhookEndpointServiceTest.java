package com.hookrelay.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.hookrelay.dto.WebhookEndpointCreateRequest;
import com.hookrelay.dto.WebhookEndpointResponse;
import com.hookrelay.dto.WebhookEndpointUpdateRequest;
import com.hookrelay.entity.WebhookEndpoint;
import com.hookrelay.enums.EventType;
import com.hookrelay.exception.InvalidWebhookUrlException;
import com.hookrelay.exception.ResourceNotFoundException;
import com.hookrelay.repository.WebhookEndpointRepository;
import com.hookrelay.security.HmacSigner;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class WebhookEndpointServiceTest {

    @Mock
    private WebhookEndpointRepository endpointRepository;

    private WebhookEndpointService service;

    @BeforeEach
    void setUp() {
        service = new WebhookEndpointService(endpointRepository, new HmacSigner());
    }

    @Test
    void registerShouldGenerateSecretWhenOmittedAndReturnUnmaskedSecret() {
        UUID id = UUID.randomUUID();
        when(endpointRepository.save(any(WebhookEndpoint.class))).thenAnswer(inv -> {
            WebhookEndpoint saved = inv.getArgument(0);
            saved.setId(id);
            return saved;
        });

        WebhookEndpointCreateRequest request = new WebhookEndpointCreateRequest(
                "Order Service",
                "https://example.com/webhooks/orders",
                Set.of(EventType.ORDER_CREATED, EventType.ORDER_CANCELLED),
                null
        );

        WebhookEndpointResponse response = service.register(request);

        assertThat(response.id()).isEqualTo(id);
        assertThat(response.name()).isEqualTo("Order Service");
        assertThat(response.secretKey()).startsWith("whsec_");
        assertThat(response.active()).isTrue();
        assertThat(response.subscribedEvents()).containsExactlyInAnyOrder(EventType.ORDER_CREATED, EventType.ORDER_CANCELLED);
    }

    @Test
    void registerShouldRejectInvalidUrl() {
        WebhookEndpointCreateRequest request = new WebhookEndpointCreateRequest(
                "Bad Endpoint",
                "ftp://example.com/hook",
                Set.of(EventType.ORDER_CREATED),
                null
        );

        assertThatThrownBy(() -> service.register(request))
                .isInstanceOf(InvalidWebhookUrlException.class);
    }

    @Test
    void updateAndDeactivateShouldModifyEndpoint() {
        UUID id = UUID.randomUUID();
        WebhookEndpoint existing = new WebhookEndpoint();
        existing.setId(id);
        existing.setName("Old Name");
        existing.setUrl("https://old.example.com/hook");
        existing.setSecretKey("whsec_abcdef1234567890");
        existing.setSubscribedEvents(Set.of(EventType.ORDER_CREATED));
        existing.setActive(true);

        when(endpointRepository.findById(id)).thenReturn(Optional.of(existing));
        when(endpointRepository.save(any(WebhookEndpoint.class))).thenAnswer(inv -> inv.getArgument(0));

        WebhookEndpointResponse updated = service.update(id, new WebhookEndpointUpdateRequest(
                "New Name",
                "https://new.example.com/hook",
                Set.of(EventType.PAYMENT_COMPLETED),
                true
        ));

        assertThat(updated.name()).isEqualTo("New Name");
        assertThat(updated.secretKey()).isEqualTo("whsec_****7890");
        assertThat(updated.subscribedEvents()).containsExactly(EventType.PAYMENT_COMPLETED);

        service.deactivate(id);
        assertThat(existing.isActive()).isFalse();
        verify(endpointRepository, times(2)).save(existing);
    }

    @Test
    void getByIdShouldThrowWhenMissing() {
        UUID id = UUID.randomUUID();
        when(endpointRepository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getById(id))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
