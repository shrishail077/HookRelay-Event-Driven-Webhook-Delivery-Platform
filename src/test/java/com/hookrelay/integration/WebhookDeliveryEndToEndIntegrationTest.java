package com.hookrelay.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hookrelay.delivery.DeliveryProcessor;
import com.hookrelay.entity.WebhookDelivery;
import com.hookrelay.entity.WebhookEndpoint;
import com.hookrelay.entity.WebhookEvent;
import com.hookrelay.enums.DeliveryStatus;
import com.hookrelay.enums.EventType;
import com.hookrelay.kafka.EventConsumer;
import com.hookrelay.kafka.message.EventPublishedMessage;
import com.hookrelay.repository.DeliveryAttemptRepository;
import com.hookrelay.repository.OutboxMessageRepository;
import com.hookrelay.repository.WebhookDeliveryRepository;
import com.hookrelay.repository.WebhookEndpointRepository;
import com.hookrelay.repository.WebhookEventRepository;
import com.hookrelay.security.HmacSigner;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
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
class WebhookDeliveryEndToEndIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private HmacSigner hmacSigner;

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

    @Autowired
    private EventConsumer eventConsumer;

    @Autowired
    private DeliveryProcessor deliveryProcessor;

    private HttpServer mockWebhookServer;

    @BeforeEach
    void setUp() throws IOException {
        attemptRepository.deleteAllInBatch();
        deliveryRepository.deleteAllInBatch();
        outboxRepository.deleteAllInBatch();
        eventRepository.deleteAllInBatch();
        endpointRepository.deleteAll();

        mockWebhookServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        mockWebhookServer.start();
    }

    @AfterEach
    void tearDown() {
        if (mockWebhookServer != null) {
            mockWebhookServer.stop(0);
        }
    }

    @Test
    void shouldDeliverEventEndToEndWithValidHmacSignatureAndHistory() throws Exception {
        List<String> receivedPayloads = new CopyOnWriteArrayList<>();
        List<String> receivedSignatures = new CopyOnWriteArrayList<>();
        List<String> receivedTimestamps = new CopyOnWriteArrayList<>();

        mockWebhookServer.createContext("/webhook-ok", exchange -> {
            receivedPayloads.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            receivedSignatures.add(exchange.getRequestHeaders().getFirst("X-HookRelay-Signature"));
            receivedTimestamps.add(exchange.getRequestHeaders().getFirst("X-HookRelay-Timestamp"));
            byte[] resp = "{\"received\":true}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, resp.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(resp);
            }
        });

        String endpointUrl = "http://127.0.0.1:" + mockWebhookServer.getAddress().getPort() + "/webhook-ok";
        String secret = "whsec_e2e_signing_secret_1234";
        String registerJson = """
                {
                  "name": "E2E Receiver",
                  "url": "%s",
                  "subscribedEvents": ["ORDER_CREATED"],
                  "secretKey": "%s"
                }
                """.formatted(endpointUrl, secret);

        MvcResult epRes = mockMvc.perform(post("/api/webhooks")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerJson))
                .andExpect(status().isCreated())
                .andReturn();
        UUID endpointId = UUID.fromString(objectMapper.readTree(epRes.getResponse().getContentAsString()).get("id").asText());

        String eventJson = """
                {
                  "eventType": "ORDER_CREATED",
                  "source": "orders-app",
                  "idempotencyKey": "e2e-order-1",
                  "payload": {
                    "orderId": "ORD-777",
                    "total": 250.00
                  }
                }
                """;
        MvcResult evtRes = mockMvc.perform(post("/api/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(eventJson))
                .andExpect(status().isAccepted())
                .andReturn();
        UUID eventId = UUID.fromString(objectMapper.readTree(evtRes.getResponse().getContentAsString()).get("id").asText());

        WebhookDelivery delivered = awaitDeliveryStatus(eventId, endpointId, DeliveryStatus.DELIVERED, Duration.ofSeconds(15));

        assertThat(delivered.getAttemptCount()).isEqualTo(1);
        assertThat(delivered.getLastHttpStatus()).isEqualTo(200);
        assertThat(receivedPayloads).hasSize(1);
        assertThat(hmacSigner.verify(secret, receivedTimestamps.get(0), receivedPayloads.get(0), receivedSignatures.get(0))).isTrue();

        mockMvc.perform(get("/api/deliveries/{id}/attempts", delivered.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].attemptNumber").value(1))
                .andExpect(jsonPath("$[0].httpStatusCode").value(200))
                .andExpect(jsonPath("$[0].status").value("DELIVERED"));
    }

    @Test
    void shouldRetryTemporaryFailuresAndSucceedAutomatically() throws Exception {
        AtomicInteger callCount = new AtomicInteger(0);
        mockWebhookServer.createContext("/webhook-flaky", exchange -> {
            exchange.getRequestBody().readAllBytes();
            int attempt = callCount.incrementAndGet();
            int code = attempt < 3 ? 503 : 200;
            byte[] resp = ("attempt-" + attempt).getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(code, resp.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(resp);
            }
        });

        String endpointUrl = "http://127.0.0.1:" + mockWebhookServer.getAddress().getPort() + "/webhook-flaky";
        UUID endpointId = registerEndpoint("Flaky Endpoint", endpointUrl, EventType.PAYMENT_COMPLETED);
        UUID eventId = publishEvent(EventType.PAYMENT_COMPLETED, "{\"paymentId\":\"PAY-RETRY-1\"}");

        WebhookDelivery delivered = awaitDeliveryStatus(eventId, endpointId, DeliveryStatus.DELIVERED, Duration.ofSeconds(20));

        assertThat(delivered.getAttemptCount()).isEqualTo(3);
        assertThat(callCount.get()).isEqualTo(3);
        mockMvc.perform(get("/api/deliveries/{id}/attempts", delivered.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].status").value("RETRY_SCHEDULED"))
                .andExpect(jsonPath("$[1].status").value("RETRY_SCHEDULED"))
                .andExpect(jsonPath("$[2].status").value("DELIVERED"));
    }

    @Test
    void shouldStopAtMaxAttemptsAndAllowManualRetry() throws Exception {
        AtomicInteger responseStatus = new AtomicInteger(500);
        mockWebhookServer.createContext("/webhook-fail-then-recover", exchange -> {
            exchange.getRequestBody().readAllBytes();
            int code = responseStatus.get();
            byte[] resp = ("status-" + code).getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(code, resp.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(resp);
            }
        });

        String endpointUrl = "http://127.0.0.1:" + mockWebhookServer.getAddress().getPort() + "/webhook-fail-then-recover";
        UUID endpointId = registerEndpoint("Recoverable Endpoint", endpointUrl, EventType.ORDER_CANCELLED);
        UUID eventId = publishEvent(EventType.ORDER_CANCELLED, "{\"orderId\":\"ORD-FAIL-1\"}");

        WebhookDelivery failed = awaitDeliveryStatus(eventId, endpointId, DeliveryStatus.FAILED, Duration.ofSeconds(20));
        assertThat(failed.getAttemptCount()).isEqualTo(3);

        responseStatus.set(200);
        mockMvc.perform(post("/api/deliveries/{id}/retry", failed.getId()))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.maxAttempts").value(4));

        WebhookDelivery recovered = awaitDeliveryStatus(eventId, endpointId, DeliveryStatus.DELIVERED, Duration.ofSeconds(15));
        assertThat(recovered.getAttemptCount()).isEqualTo(4);
    }

    @Test
    void shouldPreventDuplicateDeliveriesAndConcurrentDoubleProcessing() throws Exception {
        AtomicInteger httpCalls = new AtomicInteger(0);
        mockWebhookServer.createContext("/webhook-once", exchange -> {
            exchange.getRequestBody().readAllBytes();
            httpCalls.incrementAndGet();
            try {
                Thread.sleep(150);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            byte[] resp = "ok".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, resp.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(resp);
            }
        });

        WebhookEndpoint endpoint = new WebhookEndpoint();
        endpoint.setName("Concurrent Test Hook");
        endpoint.setUrl("http://127.0.0.1:" + mockWebhookServer.getAddress().getPort() + "/webhook-once");
        endpoint.setSecretKey("whsec_concurrent_test_secret");
        endpoint.setSubscribedEvents(Set.of(EventType.PAYMENT_FAILED));
        endpoint.setActive(true);
        endpoint = endpointRepository.saveAndFlush(endpoint);

        WebhookEvent event = new WebhookEvent();
        event.setEventType(EventType.PAYMENT_FAILED);
        event.setSource("billing");
        event.setPayload("{\"paymentId\":\"PAY-CONC-1\"}");
        event = eventRepository.saveAndFlush(event);

        // Create delivery directly via consumer twice to verify duplicate event consumption does not duplicate deliveries
        EventPublishedMessage msg = new EventPublishedMessage(
                event.getId(), event.getEventType(), event.getSource(), event.getPayload(), Instant.now());
        eventConsumer.consumeEvent(msg);
        eventConsumer.consumeEvent(msg);

        WebhookDelivery delivery = deliveryRepository.findByEventIdAndEndpointId(event.getId(), endpoint.getId())
                .orElseThrow();

        // Race 5 threads calling DeliveryProcessor.processDelivery simultaneously
        int threads = 5;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch startGate = new CountDownLatch(1);
        List<Future<?>> futures = new java.util.ArrayList<>();
        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                startGate.await();
                deliveryProcessor.processDelivery(delivery.getId());
                return null;
            }));
        }
        startGate.countDown();
        for (Future<?> f : futures) {
            f.get(10, TimeUnit.SECONDS);
        }
        pool.shutdown();

        WebhookDelivery finalDelivery = awaitDeliveryStatus(
                event.getId(), endpoint.getId(), DeliveryStatus.DELIVERED, Duration.ofSeconds(10));
        assertThat(finalDelivery.getStatus()).isEqualTo(DeliveryStatus.DELIVERED);
        assertThat(finalDelivery.getAttemptCount()).isEqualTo(1);
        assertThat(httpCalls.get()).isEqualTo(1);
    }

    private UUID registerEndpoint(String name, String url, EventType eventType) throws Exception {
        String body = """
                {
                  "name": "%s",
                  "url": "%s",
                  "subscribedEvents": ["%s"]
                }
                """.formatted(name, url, eventType.name());
        MvcResult res = mockMvc.perform(post("/api/webhooks")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode json = objectMapper.readTree(res.getResponse().getContentAsString());
        return UUID.fromString(json.get("id").asText());
    }

    private UUID publishEvent(EventType eventType, String payloadJson) throws Exception {
        String body = """
                {
                  "eventType": "%s",
                  "source": "integration-test",
                  "payload": %s
                }
                """.formatted(eventType.name(), payloadJson);
        MvcResult res = mockMvc.perform(post("/api/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isAccepted())
                .andReturn();
        JsonNode json = objectMapper.readTree(res.getResponse().getContentAsString());
        return UUID.fromString(json.get("id").asText());
    }

    private WebhookDelivery awaitDeliveryStatus(UUID eventId, UUID endpointId, DeliveryStatus expected, Duration timeout)
            throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeout.toMillis();
        while (System.currentTimeMillis() < deadline) {
            var found = deliveryRepository.findByEventIdAndEndpointId(eventId, endpointId);
            if (found.isPresent() && found.get().getStatus() == expected) {
                return found.get();
            }
            Thread.sleep(150);
        }
        WebhookDelivery last = deliveryRepository.findByEventIdAndEndpointId(eventId, endpointId).orElse(null);
        throw new AssertionError("Timed out waiting for delivery status " + expected
                + "; last observed=" + (last != null ? last.getStatus() + " (attempts=" + last.getAttemptCount() + ")" : "null"));
    }
}
