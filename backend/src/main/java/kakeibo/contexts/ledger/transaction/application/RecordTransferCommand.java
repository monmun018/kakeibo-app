package kakeibo.contexts.ledger.transaction.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record RecordTransferCommand(
    UUID userId,
    String commandKey,
    UUID fromAccountId,
    UUID toAccountId,
    BigDecimal amount,
    LocalDate txnDate,
    String note) {}
