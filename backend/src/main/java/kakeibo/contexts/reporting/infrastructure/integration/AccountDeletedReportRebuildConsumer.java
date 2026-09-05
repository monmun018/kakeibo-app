package kakeibo.contexts.reporting.infrastructure.integration;

import java.time.YearMonth;
import kakeibo.contexts.ledger.account.application.AccountDeletedReportRebuildEvent;
import kakeibo.contexts.reporting.application.MonthlySnapshotCommandService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Listens for account safe deletion events and asynchronously rebuilds affected historical monthly
 * reporting snapshots after the deletion transaction commits.
 */
@Component
public class AccountDeletedReportRebuildConsumer {

  private static final Logger log =
      LoggerFactory.getLogger(AccountDeletedReportRebuildConsumer.class);

  private final MonthlySnapshotCommandService snapshotCommands;

  /**
   * Creates the consumer with the monthly snapshot command service.
   *
   * @param snapshotCommands service used to rebuild monthly aggregates
   */
  public AccountDeletedReportRebuildConsumer(MonthlySnapshotCommandService snapshotCommands) {
    this.snapshotCommands = snapshotCommands;
  }

  /**
   * Rebuilds snapshots for all affected calendar months after the account deletion transaction
   * commits.
   *
   * @param event event carrying the user, deleted account, and affected calendar months
   */
  @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public void onAccountDeleted(AccountDeletedReportRebuildEvent event) {
    if (event.affectedMonths() == null || event.affectedMonths().isEmpty()) {
      return;
    }
    log.info(
        "Rebuilding monthly reporting snapshots for user {} after deleting account {}, affected months: {}",
        event.userId(),
        event.accountId(),
        event.affectedMonths());
    for (YearMonth month : event.affectedMonths()) {
      try {
        snapshotCommands.rebuildMonth(event.userId(), month);
      } catch (Exception e) {
        log.error(
            "Failed to rebuild monthly snapshot for user {} month {}", event.userId(), month, e);
      }
    }
  }
}
