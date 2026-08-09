package kakeibo.contexts.imports.mail.infrastructure.maintenance;

import java.time.Clock;
import java.time.OffsetDateTime;
import kakeibo.contexts.imports.mail.infrastructure.persistence.MailImportRunRepository;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Marks only abandoned RUNNING infrastructure work timed out; ordinary slice limits stay partial.
 */
@Component
public class MailImportRunWatchdog {
  private final MailImportRunRepository runs;
  private final Clock clock;

  public MailImportRunWatchdog(MailImportRunRepository runs) {
    this(runs, Clock.systemUTC());
  }

  MailImportRunWatchdog(MailImportRunRepository runs, Clock clock) {
    this.runs = runs;
    this.clock = clock;
  }

  /** Performs the stale-running state transition without touching queued or terminal runs. */
  @Scheduled(fixedDelayString = "${mail-import.watchdog-ms:60000}")
  @Transactional
  public void timeOutStaleRuns() {
    runs.timeOutStaleRunning(OffsetDateTime.now(clock));
  }
}
