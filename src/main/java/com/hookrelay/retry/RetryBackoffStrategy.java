package com.hookrelay.retry;

import java.time.Instant;

public interface RetryBackoffStrategy {

    Instant calculateNextRetryAt(int attemptNumber, Instant fromTime);
}
