package kakeibo.contexts.ledger.account.application;

import java.time.OffsetDateTime;
import kakeibo.contexts.ledger.transaction.domain.BalanceImpact;

/** Applies transaction balance projections to their primary and optional counter accounts. */
public interface AccountBalanceUpdater {

  /** Applies every non-zero account delta represented by the transaction impact. */
  void apply(BalanceImpact impact, OffsetDateTime updatedAt);
}
