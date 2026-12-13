package com.innowise.authservice.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;

/**
 * RestClient for synchronous calls to userservice, with timeouts so a slow userservice
 * cannot block registration forever.
 */
@Configuration
public class UserServiceClientConfig {

    @Bean
    public RestClient userServiceRestClient(RestClient.Builder builder,
                                            @Value("${userservice.url}") String baseUrl,
                                            @Value("${userservice.connect-timeout}") Duration connectTimeout,
                                            @Value("${userservice.read-timeout}") Duration readTimeout) {
        HttpClient httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(connectTimeout)
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(readTimeout);
        return builder
                .baseUrl(baseUrl)
                .requestFactory(requestFactory)
                .build();
    }
}
