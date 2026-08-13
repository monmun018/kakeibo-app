package kakeibo.contexts.ledger.transaction.application;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import kakeibo.contexts.ledger.transaction.domain.Money;
import kakeibo.contexts.ledger.transaction.domain.PostingStatus;
import kakeibo.contexts.ledger.transaction.domain.TransactionSource;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;

/** Carries an accepted source transaction into the Ledger write boundary. */
public record RecordImportedTransactionCommand(
    UUID userId,
    UUID accountId,
    UUID categoryId,
    TransactionType type,
    Money money,
    LocalDate transactionDate,
    String counterpartyName,
    String note,
    PostingStatus postingStatus,
    boolean userEdited,
    String idempotencyKey,
    OffsetDateTime acceptedAt,
    TransactionSource source) {}
