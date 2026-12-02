package com.hookrelay.delivery;

import static org.assertj.core.api.Assertions.assertThat;

import com.hookrelay.config.HookRelayProperties;
import com.hookrelay.enums.EventType;
import com.hookrelay.security.HmacSigner;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class WebhookHttpClientTest {

    private HttpServer server;
    private WebhookHttpClient webhookHttpClient;
    private final HmacSigner hmacSigner = new HmacSigner();

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.start();

        HookRelayProperties properties = new HookRelayProperties();
        properties.getDelivery().setConnectTimeoutMs(500);
        properties.getDelivery().setReadTimeoutMs(400);
        properties.getDelivery().setMaxResponseBodyLength(100);

        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(500))
                .build();
        webhookHttpClient = new WebhookHttpClient(httpClient, hmacSigner, properties);
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void shouldSendSignedWebhookAndCaptureSuccessResponse() {
        AtomicReference<String> receivedBody = new AtomicReference<>();
        AtomicReference<String> receivedSignature = new AtomicReference<>();
        AtomicReference<String> receivedTimestamp = new AtomicReference<>();
        AtomicReference<String> receivedDeliveryId = new AtomicReference<>();
        AtomicReference<String> receivedEventId = new AtomicReference<>();

        server.createContext("/hook", exchange -> {
            receivedBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            receivedSignature.set(exchange.getRequestHeaders().getFirst("X-HookRelay-Signature"));
            receivedTimestamp.set(exchange.getRequestHeaders().getFirst("X-HookRelay-Timestamp"));
            receivedDeliveryId.set(exchange.getRequestHeaders().getFirst("X-HookRelay-Delivery-Id"));
            receivedEventId.set(exchange.getRequestHeaders().getFirst("X-HookRelay-Event-Id"));
            byte[] response = "{\"ok\":true}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, response.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(response);
            }
        });

        UUID deliveryId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        String secret = "whsec_my_signing_secret_1234";
        String payload = "{\"orderId\":\"ORD-42\"}";
        DeliveryWorkItem workItem = new DeliveryWorkItem(
                deliveryId,
                eventId,
                EventType.ORDER_CREATED,
                payload,
                UUID.randomUUID(),
                "http://127.0.0.1:" + server.getAddress().getPort() + "/hook",
                secret,
                true,
                0,
                5
        );

        WebhookHttpResult result = webhookHttpClient.send(workItem);

        assertThat(result.networkError()).isFalse();
        assertThat(result.httpStatusCode()).isEqualTo(200);
        assertThat(result.responseBody()).isEqualTo("{\"ok\":true}");
        assertThat(result.errorDescription()).isNull();
        assertThat(receivedBody.get()).isEqualTo(payload);
        assertThat(receivedDeliveryId.get()).isEqualTo(deliveryId.toString());
        assertThat(receivedEventId.get()).isEqualTo(eventId.toString());
        assertThat(hmacSigner.verify(secret, receivedTimestamp.get(), payload, receivedSignature.get())).isTrue();
    }

    @Test
    void shouldCaptureTimeoutAsNetworkError() {
        server.createContext("/slow", exchange -> {
            try {
                Thread.sleep(900);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });

        DeliveryWorkItem workItem = new DeliveryWorkItem(
                UUID.randomUUID(),
                UUID.randomUUID(),
                EventType.PAYMENT_COMPLETED,
                "{\"paymentId\":\"PAY-1\"}",
                UUID.randomUUID(),
                "http://127.0.0.1:" + server.getAddress().getPort() + "/slow",
                "whsec_test_1234567890",
                true,
                0,
                5
        );

        WebhookHttpResult result = webhookHttpClient.send(workItem);

        assertThat(result.networkError()).isTrue();
        assertThat(result.httpStatusCode()).isNull();
        assertThat(result.errorDescription()).contains("timed out");
    }
}
