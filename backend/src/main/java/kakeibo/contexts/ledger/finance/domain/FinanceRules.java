package kakeibo.contexts.ledger.finance.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import kakeibo.sharedkernel.domain.Currency;

/** Pure financial arithmetic shared by obligations, statements and reconciliation. */
public final class FinanceRules {
  private static final BigDecimal MAX_MONEY = new BigDecimal("1000000000000");

  private FinanceRules() {}

  /**
   * Rejects unsupported currency, excessive precision and out-of-range amounts without rounding.
   */
  public static BigDecimal money(BigDecimal amount, String currency, boolean signed) {
    Currency unit = Currency.of(currency);
    int scale = unit == Currency.USD ? 2 : 0;
    if (amount == null
        || (!signed && amount.signum() <= 0)
        || amount.abs().compareTo(MAX_MONEY) > 0
        || amount.stripTrailingZeros().scale() > scale) {
      throw new IllegalArgumentException("Invalid monetary amount or currency precision");
    }
    return amount;
  }

  /** Applies a positive principal repayment without allowing an obligation to become negative. */
  public static BigDecimal afterRepayment(BigDecimal outstanding, BigDecimal principal) {
    if (principal == null || principal.signum() <= 0 || principal.compareTo(outstanding) > 0) {
      throw new IllegalArgumentException("Principal exceeds the outstanding balance");
    }
    return outstanding.subtract(principal);
  }

  /** Clamps a contractual closing day to the actual end of the selected calendar month. */
  public static LocalDate closingDate(LocalDate month, int day) {
    requireDay(day);
    YearMonth ym = YearMonth.from(month);
    return ym.atDay(Math.min(day, ym.lengthOfMonth()));
  }

  /** Finds the first clamped due day strictly later than the closing date. */
  public static LocalDate dueDate(LocalDate closing, int day) {
    LocalDate candidate = closingDate(closing, day);
    return candidate.isAfter(closing) ? candidate : closingDate(closing.plusMonths(1), day);
  }

  /** Computes only the posted discrepancy; pending effects never enter the adjustment twice. */
  public static BigDecimal reconciliationDelta(BigDecimal posted, BigDecimal actual) {
    return actual.subtract(posted);
  }

  /** Rejects impossible contractual day numbers before calendar clamping. */
  private static void requireDay(int day) {
    if (day < 1 || day > 31) throw new IllegalArgumentException("Day must be between 1 and 31");
  }
}
