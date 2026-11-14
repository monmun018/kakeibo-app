package kakeibo.contexts.ledger.transaction.application;

import java.util.UUID;
import kakeibo.contexts.ledger.transaction.domain.Transaction;
import kakeibo.contexts.ledger.transaction.domain.Transaction.EntryReviewDecision;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;
import kakeibo.sharedkernel.domain.CategoryType;
import kakeibo.sharedkernel.domain.Currency;

/** Resolves and reviews the Ledger target selected by an external import workflow. */
public interface ImportedTransactionTargetResolver {

    /** Resolves owned account and optional category facts or raises Ledger's not-found contract. */
    ImportedTransactionTarget resolve(UUID userId, UUID accountId, UUID categoryId);

    /** Carries only the Ledger facts needed to delegate imported-row review to the aggregate rule. */
    record ImportedTransactionTarget(
            UUID accountId, Currency accountCurrency, UUID categoryId, CategoryType categoryType) {

        /** Evaluates account-currency and optional category-direction compatibility for one row. */
        public EntryReviewDecision review(TransactionType transactionType, String currencyCode) {
            Currency transactionCurrency;
            try {
                transactionCurrency = Currency.of(currencyCode);
            } catch (IllegalArgumentException exception) {
                return EntryReviewDecision.CURRENCY_MISMATCH;
            }
            return Transaction.reviewEntry(
                    accountCurrency, categoryType, transactionType, transactionCurrency);
        }
    }
}
