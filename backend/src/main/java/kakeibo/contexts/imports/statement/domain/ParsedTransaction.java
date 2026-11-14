package kakeibo.contexts.imports.statement.domain;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Represents one normalized statement row before it is reviewed and committed to Ledger. */
public record ParsedTransaction(
        LocalDate txnDate,
        String description,
        BigDecimal amountSigned,
        String currency,
        Type type,
        BigDecimal runningBalance,
        String rawLine) {

    /** Direction inferred from the signed statement amount and profile markers. */
    public enum Type {
        INCOME,
        EXPENSE
    }
}
