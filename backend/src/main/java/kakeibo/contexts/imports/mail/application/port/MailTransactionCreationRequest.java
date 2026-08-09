package kakeibo.contexts.imports.mail.application.port;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Immutable source and reviewed values required to create the linked Ledger transaction. */
public record MailTransactionCreationRequest(
    UUID candidateId,
    int confirmationGeneration,
    UUID userId,
    UUID accountId,
    UUID categoryId,
    BigDecimal amount,
    LocalDate transactionDate,
    String merchant,
    String note,
    String postingStatus,
    String providerTransactionId,
    String sourceMessageFingerprint) {}
