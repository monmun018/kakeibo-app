package com.example.kakeibo.contexts.receipt.infrastructure.messaging;

import com.example.kakeibo.contexts.receipt.infrastructure.external.ReceiptOcrApplicationService;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class ReceiptOcrJobConsumer {

    private final ObjectMapper objectMapper;
    private final ReceiptOcrApplicationService receiptOcrApplicationService;
    private final Counter processedCounter;
    private final Counter failedCounter;

    public ReceiptOcrJobConsumer(
            ObjectMapper objectMapper,
            ReceiptOcrApplicationService receiptOcrApplicationService,
            MeterRegistry meterRegistry) {
        this.objectMapper = objectMapper;
        this.receiptOcrApplicationService = receiptOcrApplicationService;
        this.processedCounter = Counter.builder("kakeibo_receipt_ocr_consume_total")
                .tag("result", "processed")
                .register(meterRegistry);
        this.failedCounter = Counter.builder("kakeibo_receipt_ocr_consume_total")
                .tag("result", "failed")
                .register(meterRegistry);
    }

    @RabbitListener(
            queues = "${receipt.ocr.queue:kakeibo.receipt.ocr.jobs}",
            containerFactory = "receiptOcrRabbitListenerContainerFactory")
    @Transactional
    public void onMessage(String payloadJson) {
        try {
            ReceiptOcrJobQueuedEvent event = objectMapper.readValue(payloadJson, ReceiptOcrJobQueuedEvent.class);
            receiptOcrApplicationService.processQueuedJob(event.jobId());
            processedCounter.increment();
        } catch (Exception ex) {
            failedCounter.increment();
            throw new IllegalArgumentException("Invalid receipt OCR payload", ex);
        }
    }
}
