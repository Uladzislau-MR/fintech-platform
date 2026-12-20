package com.innowise.paymentservice.client;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

import java.time.Duration;

/**
 * Simulates a third-party payment gateway: asks an external API (random.org by default) for a random number.
 */
@Component
public class RandomNumberClient {

    static final String PATH = "/integers/?num=1&min=1&max=1000&col=1&base=10&format=plain&rnd=new";

    private final WebClient webClient;
    private final Duration timeout;

    public RandomNumberClient(@Qualifier("randomApiWebClient") WebClient webClient,
                              @Value("${random-api.timeout}") Duration timeout) {
        this.webClient = webClient;
        this.timeout = timeout;
    }

    /**
     * @throws RuntimeException if the API is unavailable, too slow or returns something that is not a number
     */
    public int nextNumber() {
        String body = webClient.get()
                .uri(PATH)
                .retrieve()
                .bodyToMono(String.class)
                .block(timeout);
        if (body == null) {
            throw new IllegalStateException("Random number API returned an empty body");
        }
        return Integer.parseInt(body.trim());
    }
}
