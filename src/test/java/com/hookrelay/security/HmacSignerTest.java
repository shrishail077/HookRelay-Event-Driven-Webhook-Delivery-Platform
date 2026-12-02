package com.hookrelay.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class HmacSignerTest {

    private final HmacSigner signer = new HmacSigner();

    @Test
    void signAndVerifyShouldSucceedForMatchingInputs() {
        String secret = "whsec_test_secret_123456";
        String timestamp = "1700000000";
        String payload = "{\"orderId\":\"ORD-100\"}";

        String signature = signer.sign(secret, timestamp, payload);

        assertThat(signature).startsWith("sha256=");
        assertThat(signer.verify(secret, timestamp, payload, signature)).isTrue();
        assertThat(signer.verify(secret, timestamp, "{\"orderId\":\"TAMPERED\"}", signature)).isFalse();
        assertThat(signer.verify("wrong_secret", timestamp, payload, signature)).isFalse();
        assertThat(signer.verify(secret, timestamp, payload, "invalid")).isFalse();
    }

    @Test
    void signShouldRejectBlankSecret() {
        assertThatThrownBy(() -> signer.sign("  ", "1700000000", "{}"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void generateAndMaskSecretShouldFormatCorrectly() {
        String generated = signer.generateSecretKey();
        assertThat(generated).startsWith("whsec_").hasSize(54);
        assertThat(signer.maskSecret(generated)).startsWith("whsec_****").endsWith(generated.substring(generated.length() - 4));
        assertThat(signer.maskSecret("short")).isEqualTo("****");
    }
}
