package com.hookrelay.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
public class KafkaTopicConfig {

    @Bean
    public NewTopic eventsTopic(HookRelayProperties properties) {
        HookRelayProperties.Kafka.Topics topics = properties.getKafka().getTopics();
        return TopicBuilder.name(topics.getEvents())
                .partitions(topics.getEventsPartitions())
                .replicas(1)
                .build();
    }

    @Bean
    public NewTopic deliveriesTopic(HookRelayProperties properties) {
        HookRelayProperties.Kafka.Topics topics = properties.getKafka().getTopics();
        return TopicBuilder.name(topics.getDeliveries())
                .partitions(topics.getDeliveriesPartitions())
                .replicas(1)
                .build();
    }
}
