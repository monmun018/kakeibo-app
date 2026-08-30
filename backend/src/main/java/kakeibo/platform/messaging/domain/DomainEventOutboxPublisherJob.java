package kakeibo.platform.messaging.domain;

import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import kakeibo.platform.messaging.outbox.OutboxEventEntity;
import kakeibo.platform.messaging.outbox.OutboxEventRepository;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Scheduled publisher job that delivers pending domain events from the transactional outbox to the
 * shared durable {@code kakeibo.domain-events} topic exchange.
 *
 * <p>Owns only the five approved domain-event prefixes ({@code ledger.budget-impact.}, {@code
 * receipt.review.}, {@code mail.candidate.}, {@code export.job.}, and {@code budget.threshold.}),
 * deduplicates merged candidate rows by {@code eventId}, and preserves independent publish/retry
 * semantics so a single message failure does not halt the delivery loop.
 */
@Component
public class DomainEventOutboxPublisherJob {

  private static final List<String> PREFIXES =
      List.of(
          "ledger.budget-impact.",
          "receipt.review.",
          "mail.candidate.",
          "export.job.",
          "budget.threshold.");

  private static final int BATCH_SIZE_PER_PREFIX = 100;

  private final OutboxEventRepository outboxEventRepository;
  private final RabbitTemplate rabbitTemplate;
  private final DomainEventMessagingProperties properties;

  /**
   * Constructs the domain-event outbox publisher job.
   *
   * @param outboxEventRepository repository for reading and updating outbox events
   * @param rabbitTemplate template used to send AMQP messages to RabbitMQ
   * @param properties configuration properties for domain event messaging
   */
  public DomainEventOutboxPublisherJob(
      OutboxEventRepository outboxEventRepository,
      RabbitTemplate rabbitTemplate,
      DomainEventMessagingProperties properties) {
    this.outboxEventRepository = outboxEventRepository;
    this.rabbitTemplate = rabbitTemplate;
    this.properties = properties;
  }

  /**
   * Polls the shared transactional outbox for pending domain events across all approved prefixes,
   * deduplicates them by unique event ID, and publishes each event to the central domain-events
   * exchange.
   *
   * <p>Structured execution flow:
   *
   * <ol>
   *   <li>Step 1: Query publishable events for each approved domain prefix within configured retry
   *       limits.
   *   <li>Step 2: Deduplicate candidate events into an encounter-ordered map keyed by {@code
   *       eventId}.
   *   <li>Step 3: Publish each event independently, updating status to {@code PUBLISHED} or {@code
   *       FAILED}.
   * </ol>
   */
  @Scheduled(fixedDelayString = "${app.domain-events.outbox-poll-ms:2000}")
  @Transactional
  public void publishPendingEvents() {
    // Step 1 & 2: Query each approved prefix and deduplicate candidate events by unique eventId
    Map<UUID, OutboxEventEntity> pendingEvents = new LinkedHashMap<>();
    int maxRetries = properties.getOutboxMaxRetries();
    for (String prefix : PREFIXES) {
      List<OutboxEventEntity> eventsForPrefix =
          outboxEventRepository.findPublishableByRoutingKeyPrefix(
              prefix, maxRetries, BATCH_SIZE_PER_PREFIX);
      for (OutboxEventEntity event : eventsForPrefix) {
        pendingEvents.putIfAbsent(event.getEventId(), event);
      }
    }

    // Step 3: Publish each event independently and record the individual outcome
    for (OutboxEventEntity event : pendingEvents.values()) {
      try {
        rabbitTemplate.convertAndSend(
            properties.getExchange(), event.getRoutingKey(), event.getPayloadJson());
        event.setStatus("PUBLISHED");
        event.setPublishedAt(OffsetDateTime.now());
      } catch (Exception ex) {
        event.setStatus("FAILED");
        event.setRetryCount(event.getRetryCount() + 1);
      }
      event.setUpdatedAt(OffsetDateTime.now());
      outboxEventRepository.save(event);
    }
  }
}
