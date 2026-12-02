package com.hookrelay.delivery;

import com.hookrelay.config.HookRelayProperties;
import com.hookrelay.security.HmacSigner;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.time.Instant;
import org.springframework.stereotype.Component;

@Component
public class WebhookHttpClient {

    private static final String HEADER_EVENT_ID = "X-HookRelay-Event-Id";
    private static final String HEADER_DELIVERY_ID = "X-HookRelay-Delivery-Id";
    private static final String HEADER_EVENT_TYPE = "X-HookRelay-Event-Type";
    private static final String HEADER_TIMESTAMP = "X-HookRelay-Timestamp";
    private static final String HEADER_SIGNATURE = "X-HookRelay-Signature";
    private static final String HEADER_IDEMPOTENCY_KEY = "Idempotency-Key";

    private final HttpClient httpClient;
    private final HmacSigner hmacSigner;
    private final HookRelayProperties properties;

    public WebhookHttpClient(HttpClient httpClient, HmacSigner hmacSigner, HookRelayProperties properties) {
        this.httpClient = httpClient;
        this.hmacSigner = hmacSigner;
        this.properties = properties;
    }

    public WebhookHttpResult send(DeliveryWorkItem workItem) {
        Instant requestTime = Instant.now();
        String timestamp = String.valueOf(requestTime.getEpochSecond());
        String payload = workItem.payload() != null ? workItem.payload() : "";
        String signature = hmacSigner.sign(workItem.secretKey(), timestamp, payload);

        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(workItem.endpointUrl()))
                    .timeout(Duration.ofMillis(properties.getDelivery().getReadTimeoutMs()))
                    .header("Content-Type", "application/json")
                    .header("User-Agent", "HookRelay/1.0")
                    .header(HEADER_EVENT_ID, workItem.eventId().toString())
                    .header(HEADER_DELIVERY_ID, workItem.deliveryId().toString())
                    .header(HEADER_EVENT_TYPE, workItem.eventType().name())
                    .header(HEADER_TIMESTAMP, timestamp)
                    .header(HEADER_SIGNATURE, signature)
                    .header(HEADER_IDEMPOTENCY_KEY, workItem.deliveryId().toString())
                    .POST(HttpRequest.BodyPublishers.ofString(payload))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            Instant responseTime = Instant.now();
            long durationMs = Duration.between(requestTime, responseTime).toMillis();
            int statusCode = response.statusCode();
            String body = truncate(response.body(), properties.getDelivery().getMaxResponseBodyLength());
            String error = (statusCode >= 200 && statusCode < 300)
                    ? null
                    : "Endpoint returned HTTP status " + statusCode;

            return new WebhookHttpResult(false, statusCode, body, error, requestTime, responseTime, durationMs);
        } catch (HttpTimeoutException ex) {
            Instant responseTime = Instant.now();
            return new WebhookHttpResult(
                    true,
                    null,
                    null,
                    "HTTP request timed out: " + safeMessage(ex),
                    requestTime,
                    responseTime,
                    Duration.between(requestTime, responseTime).toMillis()
            );
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            Instant responseTime = Instant.now();
            return new WebhookHttpResult(
                    true,
                    null,
                    null,
                    "HTTP delivery interrupted",
                    requestTime,
                    responseTime,
                    Duration.between(requestTime, responseTime).toMillis()
            );
        } catch (IOException | IllegalArgumentException ex) {
            Instant responseTime = Instant.now();
            return new WebhookHttpResult(
                    true,
                    null,
                    null,
                    "HTTP request failed: " + safeMessage(ex),
                    requestTime,
                    responseTime,
                    Duration.between(requestTime, responseTime).toMillis()
            );
        }
    }

    private String truncate(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength);
    }

    private String safeMessage(Throwable ex) {
        return ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName();
    }
}
