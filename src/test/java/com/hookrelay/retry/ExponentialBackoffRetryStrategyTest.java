package com.hookrelay.retry;

import static org.assertj.core.api.Assertions.assertThat;

import com.hookrelay.config.HookRelayProperties;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ExponentialBackoffRetryStrategyTest {

    private ExponentialBackoffRetryStrategy strategy;

    @BeforeEach
    void setUp() {
        HookRelayProperties properties = new HookRelayProperties();
        properties.getRetry().setBaseDelaySeconds(10);
        properties.getRetry().setMaxDelaySeconds(60);
        properties.getRetry().setBackoffMultiplier(2.0);
        strategy = new ExponentialBackoffRetryStrategy(properties);
    }

    @Test
    void shouldApplyExponentialBackoffAndCapAtMaxDelay() {
        Instant now = Instant.parse("2026-01-01T00:00:00Z");

        assertThat(strategy.calculateNextRetryAt(1, now)).isEqualTo(now.plusSeconds(10));
        assertThat(strategy.calculateNextRetryAt(2, now)).isEqualTo(now.plusSeconds(20));
        assertThat(strategy.calculateNextRetryAt(3, now)).isEqualTo(now.plusSeconds(40));
        assertThat(strategy.calculateNextRetryAt(4, now)).isEqualTo(now.plusSeconds(60));
    }
}
