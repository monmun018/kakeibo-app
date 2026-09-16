package kakeibo.contexts.ledger.transaction.domain;

import java.util.UUID;
import kakeibo.sharedkernel.domain.CategoryType;
import kakeibo.sharedkernel.domain.Currency;

/** Carries current locked relationship facts used to validate one final Ledger write. */
public record TransactionWriteFacts(
    UUID accountId, Currency accountCurrency, UUID categoryId, CategoryType categoryType) {}
