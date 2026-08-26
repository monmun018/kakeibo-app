package kakeibo.contexts.ledger.transaction.application;

import java.time.LocalDate;
import java.util.UUID;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;

/** Identifies filters and paging for a transaction list projection. */
public record ListTransactionsQuery(
    UUID userId,
    LocalDate from,
    LocalDate to,
    UUID accountId,
    UUID categoryId,
    TransactionType type,
    String query,
    int page,
    int size) {}
