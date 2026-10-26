package kakeibo.api.contract.transactions;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import java.util.Locale;

/**
 * Restricts ordinary mutation payloads; financial principal is created only by its owning workflow.
 */
public enum ManualTransactionTypeDto {
  INCOME,
  EXPENSE,
  TRANSFER;

  /** Rejects principal/adjustment kinds before an ordinary mutation can reach the Ledger. */
  @JsonCreator
  public static ManualTransactionTypeDto of(String raw) {
    if (raw == null) throw new IllegalArgumentException("Transaction type required");
    return valueOf(raw.trim().toUpperCase(Locale.ROOT));
  }

  /** Preserves the existing lowercase income/expense/transfer JSON contract. */
  @JsonValue
  public String value() {
    return name().toLowerCase(Locale.ROOT);
  }
}
