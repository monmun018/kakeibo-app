package kakeibo.contexts.receipt.domain.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Command parameters for confirming a reviewed receipt draft into a canonical ledger transaction.
 */
public record ReceiptConfirmCommand(
    String merchant,
    LocalDate receiptDate,
    String currency,
    BigDecimal totalAmount,
    UUID accountId,
    UUID categoryId,
    String note) {}
