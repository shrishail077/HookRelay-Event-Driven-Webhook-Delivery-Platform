package com.hookrelay.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "hookrelay")
public class HookRelayProperties {

    private final Kafka kafka = new Kafka();
    private final Outbox outbox = new Outbox();
    private final Delivery delivery = new Delivery();
    private final Retry retry = new Retry();

    public Kafka getKafka() {
        return kafka;
    }

    public Outbox getOutbox() {
        return outbox;
    }

    public Delivery getDelivery() {
        return delivery;
    }

    public Retry getRetry() {
        return retry;
    }

    public static class Kafka {
        private final Topics topics = new Topics();

        public Topics getTopics() {
            return topics;
        }

        public static class Topics {
            private String events = "hookrelay.events";
            private String deliveries = "hookrelay.deliveries";
            private int eventsPartitions = 3;
            private int deliveriesPartitions = 6;

            public String getEvents() {
                return events;
            }

            public void setEvents(String events) {
                this.events = events;
            }

            public String getDeliveries() {
                return deliveries;
            }

            public void setDeliveries(String deliveries) {
                this.deliveries = deliveries;
            }

            public int getEventsPartitions() {
                return eventsPartitions;
            }

            public void setEventsPartitions(int eventsPartitions) {
                this.eventsPartitions = eventsPartitions;
            }

            public int getDeliveriesPartitions() {
                return deliveriesPartitions;
            }

            public void setDeliveriesPartitions(int deliveriesPartitions) {
                this.deliveriesPartitions = deliveriesPartitions;
            }
        }
    }

    public static class Outbox {
        private long pollIntervalMs = 2000;
        private int batchSize = 50;
        private int maxRetries = 5;

        public long getPollIntervalMs() {
            return pollIntervalMs;
        }

        public void setPollIntervalMs(long pollIntervalMs) {
            this.pollIntervalMs = pollIntervalMs;
        }

        public int getBatchSize() {
            return batchSize;
        }

        public void setBatchSize(int batchSize) {
            this.batchSize = batchSize;
        }

        public int getMaxRetries() {
            return maxRetries;
        }

        public void setMaxRetries(int maxRetries) {
            this.maxRetries = maxRetries;
        }
    }

    public static class Delivery {
        private int connectTimeoutMs = 3000;
        private int readTimeoutMs = 5000;
        private int maxResponseBodyLength = 4000;
        private final Pool pool = new Pool();

        public int getConnectTimeoutMs() {
            return connectTimeoutMs;
        }

        public void setConnectTimeoutMs(int connectTimeoutMs) {
            this.connectTimeoutMs = connectTimeoutMs;
        }

        public int getReadTimeoutMs() {
            return readTimeoutMs;
        }

        public void setReadTimeoutMs(int readTimeoutMs) {
            this.readTimeoutMs = readTimeoutMs;
        }

        public int getMaxResponseBodyLength() {
            return maxResponseBodyLength;
        }

        public void setMaxResponseBodyLength(int maxResponseBodyLength) {
            this.maxResponseBodyLength = maxResponseBodyLength;
        }

        public Pool getPool() {
            return pool;
        }

        public static class Pool {
            private int coreSize = 4;
            private int maxSize = 16;
            private int queueCapacity = 200;

            public int getCoreSize() {
                return coreSize;
            }

            public void setCoreSize(int coreSize) {
                this.coreSize = coreSize;
            }

            public int getMaxSize() {
                return maxSize;
            }

            public void setMaxSize(int maxSize) {
                this.maxSize = maxSize;
            }

            public int getQueueCapacity() {
                return queueCapacity;
            }

            public void setQueueCapacity(int queueCapacity) {
                this.queueCapacity = queueCapacity;
            }
        }
    }

    public static class Retry {
        private int maxAttempts = 5;
        private long baseDelaySeconds = 10;
        private long maxDelaySeconds = 600;
        private double backoffMultiplier = 2.0;
        private long pollIntervalMs = 5000;
        private int batchSize = 50;

        public int getMaxAttempts() {
            return maxAttempts;
        }

        public void setMaxAttempts(int maxAttempts) {
            this.maxAttempts = maxAttempts;
        }

        public long getBaseDelaySeconds() {
            return baseDelaySeconds;
        }

        public void setBaseDelaySeconds(long baseDelaySeconds) {
            this.baseDelaySeconds = baseDelaySeconds;
        }

        public long getMaxDelaySeconds() {
            return maxDelaySeconds;
        }

        public void setMaxDelaySeconds(long maxDelaySeconds) {
            this.maxDelaySeconds = maxDelaySeconds;
        }

        public double getBackoffMultiplier() {
            return backoffMultiplier;
        }

        public void setBackoffMultiplier(double backoffMultiplier) {
            this.backoffMultiplier = backoffMultiplier;
        }

        public long getPollIntervalMs() {
            return pollIntervalMs;
        }

        public void setPollIntervalMs(long pollIntervalMs) {
            this.pollIntervalMs = pollIntervalMs;
        }

        public int getBatchSize() {
            return batchSize;
        }

        public void setBatchSize(int batchSize) {
            this.batchSize = batchSize;
        }
    }
}
