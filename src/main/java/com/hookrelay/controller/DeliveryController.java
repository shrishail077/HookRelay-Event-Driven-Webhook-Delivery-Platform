package com.hookrelay.controller;

import com.hookrelay.dto.DeliveryAttemptResponse;
import com.hookrelay.dto.PagedResponse;
import com.hookrelay.dto.WebhookDeliveryResponse;
import com.hookrelay.enums.DeliveryStatus;
import com.hookrelay.enums.EventType;
import com.hookrelay.service.DeliveryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.UUID;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/deliveries")
@Tag(name = "Webhook Deliveries", description = "Inspect delivery status, attempt history, and trigger manual retries")
public class DeliveryController {

    private final DeliveryService deliveryService;

    public DeliveryController(DeliveryService deliveryService) {
        this.deliveryService = deliveryService;
    }

    @GetMapping
    @Operation(summary = "List webhook deliveries", description = "Returns paginated deliveries with optional status, eventType, endpointId, and eventId filters")
    @ApiResponse(responseCode = "200", description = "Deliveries retrieved")
    public ResponseEntity<PagedResponse<WebhookDeliveryResponse>> list(
            @Parameter(description = "Filter by delivery status") @RequestParam(required = false) DeliveryStatus status,
            @Parameter(description = "Filter by event type") @RequestParam(required = false) EventType eventType,
            @Parameter(description = "Filter by endpoint ID") @RequestParam(required = false) UUID endpointId,
            @Parameter(description = "Filter by event ID") @RequestParam(required = false) UUID eventId,
            @ParameterObject @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return ResponseEntity.ok(deliveryService.listDeliveries(status, eventType, endpointId, eventId, pageable));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get delivery by ID")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Delivery found"),
            @ApiResponse(responseCode = "404", description = "Delivery not found")
    })
    public ResponseEntity<WebhookDeliveryResponse> getById(@PathVariable UUID id) {
        return ResponseEntity.ok(deliveryService.getById(id));
    }

    @GetMapping("/{id}/attempts")
    @Operation(summary = "Get delivery attempt history", description = "Returns all recorded HTTP delivery attempts for the specified delivery")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Delivery attempts retrieved"),
            @ApiResponse(responseCode = "404", description = "Delivery not found")
    })
    public ResponseEntity<List<DeliveryAttemptResponse>> getAttempts(@PathVariable UUID id) {
        return ResponseEntity.ok(deliveryService.getAttempts(id));
    }

    @PostMapping("/{id}/retry")
    @Operation(summary = "Manually retry a delivery", description = "Re-queues an eligible FAILED or RETRY_SCHEDULED delivery onto Kafka")
    @ApiResponses({
            @ApiResponse(responseCode = "202", description = "Delivery queued for manual retry"),
            @ApiResponse(responseCode = "404", description = "Delivery not found"),
            @ApiResponse(responseCode = "409", description = "Delivery is not in a retryable state")
    })
    public ResponseEntity<WebhookDeliveryResponse> manualRetry(@PathVariable UUID id) {
        WebhookDeliveryResponse response = deliveryService.manualRetry(id);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(response);
    }
}
