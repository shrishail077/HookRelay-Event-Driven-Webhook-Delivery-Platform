package com.hookrelay.retry;

import com.hookrelay.config.HookRelayProperties;
import java.time.Instant;
import org.springframework.stereotype.Component;

@Component
public class ExponentialBackoffRetryStrategy implements RetryBackoffStrategy {

    private final HookRelayProperties properties;

    public ExponentialBackoffRetryStrategy(HookRelayProperties properties) {
        this.properties = properties;
    }

    @Override
    public Instant calculateNextRetryAt(int attemptNumber, Instant fromTime) {
        int exponent = Math.max(0, attemptNumber - 1);
        long baseDelay = properties.getRetry().getBaseDelaySeconds();
        long maxDelay = properties.getRetry().getMaxDelaySeconds();
        double multiplier = properties.getRetry().getBackoffMultiplier();

        double rawDelay = baseDelay * Math.pow(multiplier, exponent);
        long delaySeconds = Math.min(maxDelay, Math.max(1L, Math.round(rawDelay)));
        return fromTime.plusSeconds(delaySeconds);
    }
}
