package com.innowise.orderservice.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

@Configuration
public class KafkaConsumerConfig {

    /**
     * A failing record (e.g. database briefly unavailable) is retried 3 times with 1 s pause,
     * then logged and skipped, so one bad message does not block the partition forever.
     * Unreadable JSON is not retried at all (ErrorHandlingDeserializer, see application.yml).
     */
    @Bean
    public CommonErrorHandler kafkaErrorHandler() {
        return new DefaultErrorHandler(new FixedBackOff(1000L, 3L));
    }
}
