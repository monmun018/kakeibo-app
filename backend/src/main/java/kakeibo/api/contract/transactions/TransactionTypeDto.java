package kakeibo.api.contract.transactions;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import java.util.Arrays;
import java.util.Locale;

/** Preserves the lowercase transaction-type HTTP contract at the delivery boundary. */
public enum TransactionTypeDto {
  INCOME("income"),
  EXPENSE("expense"),
  TRANSFER("transfer"),
  OPENING_BALANCE("opening_balance"),
  ADJUSTMENT("adjustment"),
  LOAN_DRAWDOWN("loan_drawdown"),
  LOAN_LENDING("loan_lending"),
  LOAN_REPAYMENT("loan_repayment"),
  LOAN_COLLECTION("loan_collection");

  private final String value;

  TransactionTypeDto(String value) {
    this.value = value;
  }

  /** Parses the stable case-insensitive HTTP value. */
  @JsonCreator
  public static TransactionTypeDto of(String raw) {
    if (raw == null || raw.isBlank()) {
      throw new IllegalArgumentException("read transaction type is required");
    }
    String normalized = raw.trim().toLowerCase(Locale.ROOT);
    return Arrays.stream(values())
        .filter(type -> type.value.equals(normalized))
        .findFirst()
        .orElseThrow(
            () -> new IllegalArgumentException("type must be one of income, expense, transfer"));
  }

  /** Returns the stable lowercase HTTP value. */
  @JsonValue
  public String value() {
    return value;
  }
}
