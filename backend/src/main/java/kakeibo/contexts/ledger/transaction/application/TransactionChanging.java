package kakeibo.contexts.ledger.transaction.application;

import java.time.LocalDate;
import java.util.UUID;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;

/**
 * Synchronous pre-write fact allowing linked financial workflows to reject unsafe generic edits.
 */
public record TransactionChanging(
    UUID userId,
    UUID transactionId,
    UUID accountId,
    UUID toAccountId,
    LocalDate date,
    TransactionType type) {}
