package kakeibo.contexts.ledger.transaction.application;

import java.time.LocalDate;
import java.util.UUID;
import kakeibo.contexts.ledger.transaction.domain.ReadTransactionType;

public record ListTransactionsQuery(
    UUID userId,
    LocalDate from,
    LocalDate to,
    UUID accountId,
    UUID categoryId,
    ReadTransactionType type,
    int page,
    int size) {}
