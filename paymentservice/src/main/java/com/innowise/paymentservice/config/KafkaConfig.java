package com.innowise.paymentservice.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

/**
 * Creates the payment-events topic on startup if it does not exist yet.
 */
@Configuration
public class KafkaConfig {

    @Bean
    public NewTopic paymentEventsTopic(@Value("${payment.events-topic}") String topic,
                                       @Value("${payment.events-topic-partitions}") int partitions,
                                       @Value("${payment.events-topic-replicas}") int replicas) {
        return TopicBuilder.name(topic).partitions(partitions).replicas(replicas).build();
    }
}
