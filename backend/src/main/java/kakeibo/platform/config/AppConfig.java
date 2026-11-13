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

/**
 * Configures application-wide JPA entity/repository scanning, scheduling, async execution, and
 * core infrastructure beans.
 */
@Configuration
@EntityScan(basePackages = {"kakeibo.contexts", "kakeibo.platform.messaging.outbox"})
@EnableJpaRepositories(basePackages = {"kakeibo.contexts", "kakeibo.platform.messaging.outbox"})
@EnableScheduling
@EnableAsync
public class AppConfig {

    private static final int RECEIPT_OCR_CORE_POOL_SIZE = 2;
    private static final int RECEIPT_OCR_MAX_POOL_SIZE = 4;
    private static final int RECEIPT_OCR_QUEUE_CAPACITY = 100;

    /** Supplies the UTC time source used by constructor-injected application services. */
    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }

    /**
     * Configures the bounded {@code receiptOcrExecutor} thread pool (2 core, 4 max threads, 100
     * queued tasks) for asynchronous receipt OCR processing.
     */
    @Bean(name = "receiptOcrExecutor")
    public Executor receiptOcrExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setThreadNamePrefix("receipt-ocr-");
        executor.setCorePoolSize(RECEIPT_OCR_CORE_POOL_SIZE);
        executor.setMaxPoolSize(RECEIPT_OCR_MAX_POOL_SIZE);
        executor.setQueueCapacity(RECEIPT_OCR_QUEUE_CAPACITY);
        executor.initialize();
        return executor;
    }
}
