package kakeibo.contexts.receipt.infrastructure.messaging;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import kakeibo.contexts.receipt.application.ReceiptJobProcessor;
import kakeibo.contexts.receipt.application.ReceiptRunExecutionService;
import kakeibo.contexts.receipt.application.ReceiptRunRepository;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/** Consumes durable Receipt job events and invokes the asynchronous application processor. */
@Component
public class ReceiptOcrJobConsumer {

    private final ObjectMapper objectMapper;
    private final ReceiptJobProcessor receiptJobProcessor;
    private final ReceiptRunExecutionService runExecutionService;
    private final ReceiptRunRepository runRepo;
    private final Counter processedCounter;
    private final Counter failedCounter;

    /** Creates the consumer and its bounded processed/failed counters. */
    public ReceiptOcrJobConsumer(
            ObjectMapper objectMapper,
            ReceiptJobProcessor receiptJobProcessor,
            ReceiptRunExecutionService runExecutionService,
            ReceiptRunRepository runRepo,
            MeterRegistry meterRegistry) {
        this.objectMapper = objectMapper;
        this.receiptJobProcessor = receiptJobProcessor;
        this.runExecutionService = runExecutionService;
        this.runRepo = runRepo;
        this.processedCounter =
                Counter.builder("kakeibo_receipt_ocr_consume_total")
                        .tag("result", "processed")
                        .register(meterRegistry);
        this.failedCounter =
                Counter.builder("kakeibo_receipt_ocr_consume_total")
                        .tag("result", "failed")
                        .register(meterRegistry);
    }

    /** Parses one queued event and processes its job, rejecting malformed payloads. */
    @RabbitListener(
            queues = "${receipt.ocr.queue:kakeibo.receipt.ocr.jobs}",
            containerFactory = "receiptOcrRabbitListenerContainerFactory")
    @Transactional
    public void onMessage(String payloadJson) {
        try {
            ReceiptOcrJobQueuedEvent event =
                    objectMapper.readValue(payloadJson, ReceiptOcrJobQueuedEvent.class);
            if (event.jobId() != null && runRepo.findById(event.jobId()).isPresent()) {
                runExecutionService.executeRun(event.receiptId(), event.jobId());
            } else {
                receiptJobProcessor.process(event.jobId());
            }
            processedCounter.increment();
        } catch (Exception ex) {
            failedCounter.increment();
            throw new IllegalArgumentException("Invalid receipt OCR payload", ex);
        }
    }
}
