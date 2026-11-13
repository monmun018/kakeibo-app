package kakeibo.platform.config;

import java.time.Clock;
import java.util.concurrent.Executor;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

@Configuration
@EntityScan(basePackages = {"kakeibo.contexts", "kakeibo.platform.messaging.outbox"})
@EnableJpaRepositories(basePackages = {"kakeibo.contexts", "kakeibo.platform.messaging.outbox"})
@EnableScheduling
@EnableAsync
public class AppConfig {

    /** Supplies the UTC time source used by constructor-injected application services. */
    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }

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
