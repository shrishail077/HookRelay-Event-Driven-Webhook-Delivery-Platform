package com.hookrelay.util;

import com.hookrelay.exception.InvalidWebhookUrlException;
import java.net.URI;
import java.net.URISyntaxException;

public final class UrlValidator {

    private UrlValidator() {
    }

    public static URI validateHttpUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            throw new InvalidWebhookUrlException("Endpoint URL must not be blank");
        }
        try {
            URI uri = new URI(rawUrl.trim());
            String scheme = uri.getScheme();
            if (scheme == null || (!scheme.equalsIgnoreCase("http") && !scheme.equalsIgnoreCase("https"))) {
                throw new InvalidWebhookUrlException("Endpoint URL must use http or https scheme");
            }
            if (uri.getHost() == null || uri.getHost().isBlank()) {
                throw new InvalidWebhookUrlException("Endpoint URL must include a valid host");
            }
            return uri;
        } catch (URISyntaxException ex) {
            throw new InvalidWebhookUrlException("Invalid endpoint URL syntax: " + ex.getReason());
        }
    }
}
