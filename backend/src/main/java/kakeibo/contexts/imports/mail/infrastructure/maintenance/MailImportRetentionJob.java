package kakeibo.contexts.imports.mail.infrastructure.maintenance;

import java.time.Clock;
import java.time.OffsetDateTime;
import kakeibo.contexts.imports.mail.application.port.PurgeCounts;
import kakeibo.contexts.imports.mail.application.port.RetentionCutoffs;
import kakeibo.contexts.imports.mail.infrastructure.persistence.JpaMailImportCandidateStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Purges expired Mail Import metadata with strict, independently defined cutoffs. */
@Component
public class MailImportRetentionJob {
  private final JpaMailImportCandidateStore store;
  private final Clock clock;
  private PurgeCounts lastPurge = new PurgeCounts(0, 0, 0, 0);

  public MailImportRetentionJob(JpaMailImportCandidateStore store) {
    this(store, Clock.systemUTC());
  }

  @Autowired
  MailImportRetentionJob(JpaMailImportCandidateStore store, Clock clock) {
    this.store = store;
    this.clock = clock;
  }

  @Scheduled(cron = "${mail-import.retention-cron:0 0 3 * * *}")
  public void purgeExpiredData() {
    OffsetDateTime now = OffsetDateTime.now(clock);
    lastPurge =
        store.purgeBefore(
            new RetentionCutoffs(
                now.minusDays(30), now.minusDays(7), now.minusDays(90), now.minusDays(90)));
  }

  PurgeCounts lastPurge() {
    return lastPurge;
  }
}
