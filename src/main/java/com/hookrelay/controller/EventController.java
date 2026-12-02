package com.hookrelay.controller;

import com.hookrelay.dto.PagedResponse;
import com.hookrelay.dto.PublishEventRequest;
import com.hookrelay.dto.WebhookEventResponse;
import com.hookrelay.enums.EventType;
import com.hookrelay.service.EventService;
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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/events")
@Tag(name = "Events", description = "Publish business events and query persisted event records")
public class EventController {

    private final EventService eventService;

    public EventController(EventService eventService) {
        this.eventService = eventService;
    }

    @PostMapping
    @Operation(summary = "Publish a business event", description = "Validates and persists the event along with a transactional outbox record for async Kafka dispatch")
    @ApiResponses({
            @ApiResponse(responseCode = "202", description = "Event accepted for asynchronous webhook delivery"),
            @ApiResponse(responseCode = "400", description = "Invalid event type or payload")
    })
    public ResponseEntity<WebhookEventResponse> publish(@Valid @RequestBody PublishEventRequest request) {
        WebhookEventResponse response = eventService.publishEvent(request);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(response);
    }

    @GetMapping
    @Operation(summary = "List published events", description = "Returns paginated events with optional eventType filter")
    @ApiResponse(responseCode = "200", description = "Events retrieved")
    public ResponseEntity<PagedResponse<WebhookEventResponse>> list(
            @Parameter(description = "Filter by event type") @RequestParam(required = false) EventType eventType,
            @ParameterObject @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return ResponseEntity.ok(eventService.listEvents(eventType, pageable));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get event by ID")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Event found"),
            @ApiResponse(responseCode = "404", description = "Event not found")
    })
    public ResponseEntity<WebhookEventResponse> getById(@PathVariable UUID id) {
        return ResponseEntity.ok(eventService.getById(id));
    }
}
