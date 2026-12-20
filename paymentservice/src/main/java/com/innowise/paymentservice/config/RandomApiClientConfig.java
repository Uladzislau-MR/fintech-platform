package com.innowise.paymentservice.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.client.WebClient;

import java.time.Clock;

@Configuration
public class RandomApiClientConfig {

    @Bean
    public WebClient randomApiWebClient(WebClient.Builder builder, @Value("${random-api.url}") String baseUrl) {
        return builder.baseUrl(baseUrl).build();
    }

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
