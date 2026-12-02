package com.hookrelay.retry;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class HttpErrorClassifierTest {

    private final HttpErrorClassifier classifier = new HttpErrorClassifier();

    @Test
    void shouldClassifySuccessAndRetryableErrors() {
        assertThat(classifier.isSuccess(200)).isTrue();
        assertThat(classifier.isSuccess(204)).isTrue();
        assertThat(classifier.isSuccess(302)).isFalse();
        assertThat(classifier.isSuccess(null)).isFalse();

        assertThat(classifier.isRetryable(true, null)).isTrue();
        assertThat(classifier.isRetryable(false, 408)).isTrue();
        assertThat(classifier.isRetryable(false, 429)).isTrue();
        assertThat(classifier.isRetryable(false, 500)).isTrue();
        assertThat(classifier.isRetryable(false, 503)).isTrue();

        assertThat(classifier.isRetryable(false, 400)).isFalse();
        assertThat(classifier.isRetryable(false, 401)).isFalse();
        assertThat(classifier.isRetryable(false, 404)).isFalse();
        assertThat(classifier.isRetryable(false, 422)).isFalse();
    }
}
