package com.hookrelay.controller;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hookrelay.repository.DeliveryAttemptRepository;
import com.hookrelay.repository.OutboxMessageRepository;
import com.hookrelay.repository.WebhookDeliveryRepository;
import com.hookrelay.repository.WebhookEndpointRepository;
import com.hookrelay.repository.WebhookEventRepository;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@EmbeddedKafka(partitions = 1, topics = {"hookrelay.events.test", "hookrelay.deliveries.test"})
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ApiControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private DeliveryAttemptRepository attemptRepository;

    @Autowired
    private WebhookDeliveryRepository deliveryRepository;

    @Autowired
    private OutboxMessageRepository outboxRepository;

    @Autowired
    private WebhookEventRepository eventRepository;

    @Autowired
    private WebhookEndpointRepository endpointRepository;

    @BeforeEach
    void cleanDatabase() {
        attemptRepository.deleteAllInBatch();
        deliveryRepository.deleteAllInBatch();
        outboxRepository.deleteAllInBatch();
        eventRepository.deleteAllInBatch();
        endpointRepository.deleteAll();
    }

    @Test
    void shouldRegisterListUpdateAndDeactivateWebhookEndpoint() throws Exception {
        String createBody = """
                {
                  "name": "Orders Consumer",
                  "url": "http://localhost:9999/orders-hook",
                  "subscribedEvents": ["ORDER_CREATED", "ORDER_CANCELLED"]
                }
                """;

        MvcResult createResult = mockMvc.perform(post("/api/webhooks")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.name").value("Orders Consumer"))
                .andExpect(jsonPath("$.secretKey").isNotEmpty())
                .andExpect(jsonPath("$.active").value(true))
                .andReturn();

        JsonNode created = objectMapper.readTree(createResult.getResponse().getContentAsString());
        String endpointId = created.get("id").asText();

        mockMvc.perform(get("/api/webhooks")
                        .param("active", "true")
                        .param("eventType", "ORDER_CREATED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].id").value(endpointId));

        String updateBody = """
                {
                  "name": "Payments Consumer",
                  "url": "http://localhost:9999/payments-hook",
                  "subscribedEvents": ["PAYMENT_COMPLETED"],
                  "active": true
                }
                """;

        mockMvc.perform(put("/api/webhooks/{id}", endpointId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Payments Consumer"));

        mockMvc.perform(delete("/api/webhooks/{id}", endpointId))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/webhooks/{id}", endpointId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
    }

    @Test
    void shouldValidateRequestsAndReturnProperErrorResponses() throws Exception {
        String invalidWebhook = """
                {
                  "name": "",
                  "url": "ftp://invalid-scheme",
                  "subscribedEvents": []
                }
                """;

        mockMvc.perform(post("/api/webhooks")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidWebhook))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.name").exists())
                .andExpect(jsonPath("$.fieldErrors.url").exists())
                .andExpect(jsonPath("$.fieldErrors.subscribedEvents").exists());

        mockMvc.perform(get("/api/events/{id}", UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));

        String invalidOrderEvent = """
                {
                  "eventType": "ORDER_CREATED",
                  "payload": {
                    "amount": 100
                  }
                }
                """;

        mockMvc.perform(post("/api/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidOrderEvent))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("ORDER_CREATED payload must include 'orderId'"));
    }

    @Test
    void shouldPublishAndRetrieveEvent() throws Exception {
        String eventBody = """
                {
                  "eventType": "PAYMENT_COMPLETED",
                  "source": "checkout-api",
                  "idempotencyKey": "pay-evt-1",
                  "payload": {
                    "paymentId": "PAY-900",
                    "amount": 149.99,
                    "currency": "USD"
                  }
                }
                """;

        MvcResult result = mockMvc.perform(post("/api/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(eventBody))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.eventType").value("PAYMENT_COMPLETED"))
                .andExpect(jsonPath("$.source").value("checkout-api"))
                .andReturn();

        String eventId = objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText();

        mockMvc.perform(get("/api/events/{id}", eventId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(eventId));

        mockMvc.perform(get("/api/events").param("eventType", "PAYMENT_COMPLETED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)));
    }
}
