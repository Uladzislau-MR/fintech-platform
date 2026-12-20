package com.innowise.paymentservice.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;

/**
 * Payments are processed in the background: POST returns 202 PENDING at once,
 * the call to the external API and the Kafka event happen on this pool.
 */
@Configuration
@EnableAsync
public class AsyncConfig {

    public static final String PAYMENT_EXECUTOR = "paymentExecutor";

    @Bean(name = PAYMENT_EXECUTOR)
    public Executor paymentExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(4);
        executor.setMaxPoolSize(8);
        executor.setQueueCapacity(500);
        executor.setThreadNamePrefix("payment-");
        // finish the payments already taken before the application stops
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(30);
        executor.initialize();
        return executor;
    }
}
