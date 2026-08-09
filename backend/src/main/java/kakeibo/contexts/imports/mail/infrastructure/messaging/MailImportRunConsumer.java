package kakeibo.contexts.imports.mail.infrastructure.messaging;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import kakeibo.contexts.imports.mail.application.ProcessMailImportRunUseCase;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/** Decodes run events and lets malformed payloads dead-letter instead of infinite requeue. */
@Component
public class MailImportRunConsumer {
  private final ObjectMapper json;
  private final ProcessMailImportRunUseCase processor;
  private final Counter failed;

  public MailImportRunConsumer(
      ObjectMapper json, ProcessMailImportRunUseCase processor, MeterRegistry meters) {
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
    try {
      processor.process(json.readValue(payload, MailImportRunQueuedEvent.class).runId());
    } catch (Exception exception) {
      failed.increment();
      throw new IllegalArgumentException("Invalid mail import run payload", exception);
    }
  }
}
