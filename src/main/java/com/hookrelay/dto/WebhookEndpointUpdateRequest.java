package com.hookrelay.dto;

import com.hookrelay.enums.EventType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Set;

public record WebhookEndpointUpdateRequest(
        @NotBlank(message = "Endpoint name is required")
        @Size(max = 120, message = "Endpoint name must not exceed 120 characters")
        String name,

        @NotBlank(message = "Endpoint URL is required")
        @Size(max = 1024, message = "Endpoint URL must not exceed 1024 characters")
        @Pattern(regexp = "^https?://.+", message = "Endpoint URL must start with http:// or https://")
        String url,

        @NotEmpty(message = "At least one subscribed event type is required")
        Set<EventType> subscribedEvents,

        Boolean active
) {
}
