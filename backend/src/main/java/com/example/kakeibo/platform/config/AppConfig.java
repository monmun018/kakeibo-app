package com.example.kakeibo.platform.config;

import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;

@Configuration
@EntityScan(basePackages = {
    "com.example.kakeibo.contexts"
})
@EnableJpaRepositories(basePackages = {
    "com.example.kakeibo.contexts"
})
@EnableScheduling
@EnableAsync
public class AppConfig {

    @Bean(name = "receiptOcrExecutor")
    public Executor receiptOcrExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setThreadNamePrefix("receipt-ocr-");
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(100);
        executor.initialize();
        return executor;
    }
}
