package kakeibo.contexts.ledger.transaction.infrastructure.persistence;

import java.util.Locale;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;

/** Converts stable transaction-table strings at the transaction persistence boundary. */
public final class TransactionTypeMapper {

  private TransactionTypeMapper() {}

  /** Collapses legacy transfer posting strings into the canonical two-account transaction type. */
  public static TransactionType toDomain(String raw) {
    if (raw == null || raw.isBlank()) {
      throw new IllegalArgumentException("stored transaction type is required");
    }
    return switch (raw.trim().toLowerCase(Locale.ROOT)) {
      case "opening_balance" -> TransactionType.OPENING_BALANCE;
      case "income" -> TransactionType.INCOME;
      case "expense" -> TransactionType.EXPENSE;
      case "transfer", "transfer_in", "transfer_out" -> TransactionType.TRANSFER;
      case "adjustment" -> TransactionType.ADJUSTMENT;
      case "loan_drawdown" -> TransactionType.LOAN_DRAWDOWN;
      case "loan_lending" -> TransactionType.LOAN_LENDING;
      case "loan_repayment" -> TransactionType.LOAN_REPAYMENT;
      case "loan_collection" -> TransactionType.LOAN_COLLECTION;
      default -> throw new IllegalArgumentException("unsupported stored transaction type: " + raw);
    };
  }

  /** Returns the lowercase table value for a canonical transaction type. */
  public static String toStorage(TransactionType type) {
    if (type == null) {
      throw new IllegalArgumentException("transaction type is required");
    }
    return type.name().toLowerCase(Locale.ROOT);
  }
}
