package com.hookrelay.enums;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

public enum DeliveryStatus {
    PENDING,
    PROCESSING,
    DELIVERED,
    RETRY_SCHEDULED,
    FAILED;

    private static final Map<DeliveryStatus, Set<DeliveryStatus>> ALLOWED_TRANSITIONS =
            new EnumMap<>(DeliveryStatus.class);

    static {
        ALLOWED_TRANSITIONS.put(PENDING, EnumSet.of(PROCESSING, FAILED));
        ALLOWED_TRANSITIONS.put(PROCESSING, EnumSet.of(DELIVERED, RETRY_SCHEDULED, FAILED));
        ALLOWED_TRANSITIONS.put(RETRY_SCHEDULED, EnumSet.of(PROCESSING, PENDING, FAILED));
        ALLOWED_TRANSITIONS.put(FAILED, EnumSet.of(PENDING));
        ALLOWED_TRANSITIONS.put(DELIVERED, EnumSet.noneOf(DeliveryStatus.class));
    }

    public boolean canTransitionTo(DeliveryStatus next) {
        return next != null && ALLOWED_TRANSITIONS.getOrDefault(this, EnumSet.noneOf(DeliveryStatus.class)).contains(next);
    }

    public boolean isManuallyRetryable() {
        return this == FAILED || this == RETRY_SCHEDULED;
    }
}
