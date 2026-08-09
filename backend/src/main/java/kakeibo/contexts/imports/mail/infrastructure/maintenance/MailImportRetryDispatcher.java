package kakeibo.contexts.imports.mail.infrastructure.maintenance;

import java.time.Clock;
import java.time.OffsetDateTime;
import kakeibo.contexts.imports.mail.application.port.MailImportRunStore;
import kakeibo.contexts.imports.mail.infrastructure.persistence.MailImportRunRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Atomically requeues due retryable runs; consumers never claim them directly. */
@Component
public class MailImportRetryDispatcher {
  private final MailImportRunRepository repository;
  private final MailImportRunStore store;
  private final Clock clock;

  public MailImportRetryDispatcher(MailImportRunRepository repository, MailImportRunStore store) {
    this(repository, store, Clock.systemUTC());
  }

  @Autowired
  MailImportRetryDispatcher(
      MailImportRunRepository repository, MailImportRunStore store, Clock clock) {
    this.repository = repository;
    this.store = store;
    this.clock = clock;
  }

  /**
   * Claims a bounded due page, where each individual state/event transition is independently
   * atomic.
   */
  @Scheduled(fixedDelayString = "${mail-import.messaging.retry-dispatch-ms:1000}")
  public void dispatchDueRetries() {
    OffsetDateTime now = OffsetDateTime.now(clock);
    repository
        .findRetryEligibleForUpdate(now, PageRequest.of(0, 100))
        .forEach(run -> store.claimEligibleRetryAndAppendInNewTransaction(run.getId(), now));
  }
}
