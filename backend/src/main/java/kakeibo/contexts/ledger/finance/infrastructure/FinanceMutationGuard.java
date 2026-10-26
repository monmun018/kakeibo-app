package kakeibo.contexts.ledger.finance.infrastructure;

import kakeibo.contexts.ledger.account.application.AccountTransactionsPurging;
import kakeibo.contexts.ledger.finance.application.FinanceRepository;
import kakeibo.contexts.ledger.finance.application.FinanceWriteScope;
import kakeibo.contexts.ledger.transaction.application.TransactionChanging;
import kakeibo.sharedkernel.application.ConflictException;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Protects operation-owned money and closed statement membership from generic mutation paths. */
@Component
public class FinanceMutationGuard {
  private final FinanceRepository repo;

  /** Uses owned finance state and links without taking a second, conflicting lock order. */
  public FinanceMutationGuard(FinanceRepository repo) {
    this.repo = repo;
  }

  /** Prevents a configured credit position from silently changing its economic meaning. */
  @EventListener
  public void metadata(kakeibo.contexts.ledger.account.application.AccountMetadataChanging e) {
    if (FinanceWriteScope.active()) return;
    var book = repo.load(e.userId(), false).book();
    boolean credit = book.cards().stream().anyMatch(c -> c.accountId().equals(e.accountId()));
    boolean currencyChanged = !e.previousCurrency().equals(e.nextCurrency());
    boolean baselineChanged = e.previousBaseline().compareTo(e.nextBaseline()) != 0;
    if (credit && (!"card".equals(e.nextType()) || currencyChanged || baselineChanged))
      throw new ConflictException(
          "FINANCE_ACCOUNT_METADATA: use the financial workflow for this credit account");
    if (currencyChanged || baselineChanged) {
      boolean referenced =
          book.reconciliations().stream().anyMatch(r -> r.accountId().equals(e.accountId()))
              || repo.facts(e.userId()).stream()
                  .filter(
                      f ->
                          e.accountId().equals(f.accountId())
                              || e.accountId().equals(f.toAccountId()))
                  .anyMatch(f -> repo.linked(e.userId(), f.id()));
      if (referenced)
        throw new ConflictException(
            "FINANCE_ACCOUNT_METADATA: reconcile this account instead of replacing its economic baseline");
    }
  }

  /** Requires linked money to be changed through its reversible owning operation. */
  @EventListener
  public void changing(TransactionChanging e) {
    if (FinanceWriteScope.active()) return;
    if (repo.linked(e.userId(), e.transactionId()))
      throw new ConflictException("FINANCE_LINKED_TRANSACTION: use its financial operation");
    var book = repo.load(e.userId(), false).book();
    for (var c : book.cards()) {
      if (e.type() == kakeibo.contexts.ledger.transaction.domain.TransactionType.ADJUSTMENT
          && c.accountId().equals(e.accountId()))
        throw new ConflictException(
            "Use the credit-card statement workflow to correct a liability");
      if (e.type() == kakeibo.contexts.ledger.transaction.domain.TransactionType.TRANSFER
          && (c.accountId().equals(e.accountId()) || c.accountId().equals(e.toAccountId())))
        throw new ConflictException("Use the credit-card payment workflow for this transfer");
      for (var s : c.statements())
        if (!s.open()
            && (s.transactionIds().contains(e.transactionId())
                || (c.accountId().equals(e.accountId())
                    && !e.date().isBefore(s.from())
                    && !e.date().isAfter(s.to()))))
          throw new ConflictException("STATEMENT_REOPEN_REQUIRED");
    }
  }

  /** Prevents account deletion from removing money referenced by financial audit history. */
  @EventListener
  public void purging(AccountTransactionsPurging e) {
    if (FinanceWriteScope.active()) return;
    var book = repo.load(e.userId(), false).book();
    boolean referenced =
        book.cards().stream().anyMatch(c -> c.accountId().equals(e.accountId()))
            || book.reconciliations().stream().anyMatch(c -> c.accountId().equals(e.accountId()));
    if (!referenced)
      referenced =
          repo.facts(e.userId()).stream()
              .filter(
                  f -> e.accountId().equals(f.accountId()) || e.accountId().equals(f.toAccountId()))
              .anyMatch(f -> repo.linked(e.userId(), f.id()));
    if (referenced)
      throw new ConflictException(
          "FINANCE_ACCOUNT_HAS_HISTORY: archive this account to preserve its obligations and audit history");
  }
}
