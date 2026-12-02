package com.hookrelay.retry;

import org.springframework.stereotype.Component;

@Component
public class HttpErrorClassifier {

    public boolean isSuccess(Integer statusCode) {
        return statusCode != null && statusCode >= 200 && statusCode < 300;
    }

    public boolean isRetryable(boolean networkError, Integer statusCode) {
        if (networkError || statusCode == null) {
            return true;
        }
        if (statusCode == 408 || statusCode == 429) {
            return true;
        }
        return statusCode >= 500 && statusCode < 600;
    }
}
