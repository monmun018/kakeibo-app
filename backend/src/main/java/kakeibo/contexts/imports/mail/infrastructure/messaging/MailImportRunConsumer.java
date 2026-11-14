package kakeibo.contexts.imports.mail.infrastructure.messaging;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.UUID;
import kakeibo.contexts.imports.mail.application.MailImportRunProcessor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/** Decodes run events and lets malformed payloads dead-letter instead of infinite requeue. */
@Component
public class MailImportRunConsumer {
    private static final Logger log = LoggerFactory.getLogger(MailImportRunConsumer.class);
    private final ObjectMapper json;
    private final MailImportRunProcessor processor;
    private final Counter failed;

    public MailImportRunConsumer(
            ObjectMapper json, MailImportRunProcessor processor, MeterRegistry meters) {
        this.json = json;
        this.processor = processor;
        this.failed =
                Counter.builder("kakeibo_mail_import_consume_total")
                        .tag("result", "failed")
                        .register(meters);
    }

    /** Processes one run event; lease/idempotency makes broker redelivery safe. */
    @RabbitListener(
            queues = "${mail-import.messaging.run-queue:kakeibo.mail-import.run}",
            containerFactory = "mailImportRabbitListenerContainerFactory")
    public void onMessage(String payload) {
        long startTime = System.currentTimeMillis();
        UUID runId = null;
        try {
            runId = json.readValue(payload, MailImportRunQueuedEvent.class).runId();
            log.info("Starting mail import run processing runId={}", runId);
            processor.process(runId);
            long durationMs = System.currentTimeMillis() - startTime;
            log.info("Completed mail import run processing runId={} durationMs={}", runId, durationMs);
        } catch (Exception exception) {
            long durationMs = System.currentTimeMillis() - startTime;
            log.warn(
                    "Failed mail import run processing runId={} durationMs={} error={}",
                    runId,
                    durationMs,
                    exception.getMessage());
            failed.increment();
            throw new IllegalArgumentException("Invalid mail import run payload", exception);
        }
    }
}
