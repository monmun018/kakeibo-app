package kakeibo.contexts.ledger.transaction.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;

/**
 * Application command requesting that an imported transaction's source-controlled fields (and
 * optionally its owning account) be restored from its authoritative external source statement row.
 */
public record ResetImportedTransactionCommand(
        UUID userId,
        UUID transactionId,
        UUID sourceAccountId,
        LocalDate transactionDate,
        BigDecimal amount,
        TransactionType baseType,
        String counterpartyName,
        String description) {}
