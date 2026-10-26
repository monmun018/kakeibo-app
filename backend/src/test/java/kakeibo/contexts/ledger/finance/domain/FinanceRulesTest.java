package kakeibo.contexts.ledger.finance.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class FinanceRulesTest {
  @Test
  void dueDayClampsFebruaryAndAlwaysFollowsClosing() {
    assertThat(FinanceRules.dueDate(LocalDate.of(2027, 2, 28), 31))
        .isEqualTo(LocalDate.of(2027, 3, 31));
    assertThat(FinanceRules.closingDate(LocalDate.of(2028, 2, 1), 31))
        .isEqualTo(LocalDate.of(2028, 2, 29));
    assertThat(FinanceRules.dueDate(LocalDate.of(2026, 10, 15), 27))
        .isEqualTo(LocalDate.of(2026, 10, 27));
  }

  @Test
  void principalCannotBeOverpaidAndIsNotRoundedSilently() {
    assertThat(FinanceRules.afterRepayment(new BigDecimal("100000"), new BigDecimal("20000")))
        .isEqualByComparingTo("80000");
    assertThatThrownBy(
            () -> FinanceRules.afterRepayment(new BigDecimal("100"), new BigDecimal("101")))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> FinanceRules.money(new BigDecimal("1.1"), "JPY", false))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void reconciliationUsesPostedBalanceRatherThanPendingBookBalance() {
    assertThat(FinanceRules.reconciliationDelta(new BigDecimal("10000"), new BigDecimal("9000")))
        .isEqualByComparingTo("-1000");
  }
}
