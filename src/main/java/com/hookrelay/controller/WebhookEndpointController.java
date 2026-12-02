package com.hookrelay.controller;

import com.hookrelay.dto.PagedResponse;
import com.hookrelay.dto.WebhookEndpointCreateRequest;
import com.hookrelay.dto.WebhookEndpointResponse;
import com.hookrelay.dto.WebhookEndpointUpdateRequest;
import com.hookrelay.enums.EventType;
import com.hookrelay.service.WebhookEndpointService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/webhooks")
@Tag(name = "Webhook Endpoints", description = "Register, update, list, and deactivate webhook endpoints")
public class WebhookEndpointController {

    private final WebhookEndpointService endpointService;

    public WebhookEndpointController(WebhookEndpointService endpointService) {
        this.endpointService = endpointService;
    }

    @PostMapping
    @Operation(summary = "Register a webhook endpoint", description = "Registers a new webhook endpoint and returns its signing secret")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Webhook endpoint registered"),
            @ApiResponse(responseCode = "400", description = "Invalid request payload or URL")
    })
    public ResponseEntity<WebhookEndpointResponse> register(@Valid @RequestBody WebhookEndpointCreateRequest request) {
        WebhookEndpointResponse response = endpointService.register(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping
    @Operation(summary = "List webhook endpoints", description = "Returns paginated webhook endpoints with optional active and eventType filters")
    @ApiResponse(responseCode = "200", description = "Webhook endpoints retrieved")
    public ResponseEntity<PagedResponse<WebhookEndpointResponse>> list(
            @Parameter(description = "Filter by active status") @RequestParam(required = false) Boolean active,
            @Parameter(description = "Filter by subscribed event type") @RequestParam(required = false) EventType eventType,
            @ParameterObject @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return ResponseEntity.ok(endpointService.list(active, eventType, pageable));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get webhook endpoint by ID")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Webhook endpoint found"),
            @ApiResponse(responseCode = "404", description = "Webhook endpoint not found")
    })
    public ResponseEntity<WebhookEndpointResponse> getById(@PathVariable UUID id) {
        return ResponseEntity.ok(endpointService.getById(id));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update webhook endpoint", description = "Updates endpoint name, URL, subscribed events, and active status")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Webhook endpoint updated"),
            @ApiResponse(responseCode = "400", description = "Invalid request payload or URL"),
            @ApiResponse(responseCode = "404", description = "Webhook endpoint not found")
    })
    public ResponseEntity<WebhookEndpointResponse> update(
            @PathVariable UUID id,
            @Valid @RequestBody WebhookEndpointUpdateRequest request) {
        return ResponseEntity.ok(endpointService.update(id, request));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Deactivate webhook endpoint", description = "Soft-deactivates a webhook endpoint so it no longer receives new events")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Webhook endpoint deactivated"),
            @ApiResponse(responseCode = "404", description = "Webhook endpoint not found")
    })
    public ResponseEntity<Void> deactivate(@PathVariable UUID id) {
        endpointService.deactivate(id);
        return ResponseEntity.noContent().build();
    }
}
