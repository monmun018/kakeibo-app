package kakeibo.contexts.ledger.transaction.application;

import java.time.LocalDate;
import java.util.UUID;
import kakeibo.contexts.ledger.transaction.domain.Money;
import kakeibo.contexts.ledger.transaction.domain.PostingStatus;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;

/** Carries the Ledger facts that an importing workflow must validate before accepting a review. */
public record ValidateImportedTransactionCommand(
    UUID userId,
    UUID accountId,
    UUID categoryId,
    TransactionType type,
    Money money,
    LocalDate transactionDate,
    PostingStatus postingStatus) {}
