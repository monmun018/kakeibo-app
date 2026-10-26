package kakeibo.contexts.ledger.transaction.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import kakeibo.sharedkernel.domain.Currency;
import org.junit.jupiter.api.Test;

class FinancialTransactionTest {
  @Test
  void normalMutationJsonCannotCreateOrphanedLoanPrincipal() {
    String request =
        "{\"commandKey\":\"manual\",\"type\":\"loan_drawdown\",\"accountId\":\"00000000-0000-7000-8000-000000000003\",\"amount\":1000,\"currency\":\"JPY\",\"txnDate\":\"2026-10-26\"}";
    org.assertj.core.api.Assertions.assertThatThrownBy(
            () ->
                new tools.jackson.databind.ObjectMapper()
                    .readValue(
                        request,
                        kakeibo.api.contract.transactions.TransactionDtos.TransactionMutationRequest
                            .class))
        .isInstanceOf(RuntimeException.class);
  }

  @Test
  void signedAdjustmentCanBeReloadedAndRetainsItsNegativeCashEffect() {
    Transaction tx = stored(TransactionType.ADJUSTMENT, "-1000");
    assertThat(tx.balanceImpact().accountDelta()).isEqualByComparingTo("-1000");
    assertThat(kakeibo.api.mapper.TransactionTypeMapper.toRead(tx.type()).value())
        .isEqualTo("adjustment");
  }

  @Test
  void principalDirectionsAreReadableWithoutBecomingIncomeOrConsumption() {
    String[][] cases = {
      {"loan_drawdown", "100000"},
      {"loan_lending", "-100000"},
      {"loan_repayment", "-100000"},
      {"loan_collection", "100000"}
    };
    for (String[] row : cases) {
      TransactionType type = TransactionType.fromString(row[0]);
      assertThat(type).as(row[0]).isNotNull();
      assertThat(stored(type, "100000").balanceImpact().accountDelta())
          .isEqualByComparingTo(row[1]);
      assertThat(kakeibo.api.mapper.TransactionTypeMapper.toRead(type).value()).isEqualTo(row[0]);
    }
  }

  private Transaction stored(TransactionType type, String amount) {
    OffsetDateTime now = OffsetDateTime.parse("2026-10-26T00:00:00Z");
    return Transaction.reconstitute(
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        Currency.JPY,
        null,
        null,
        null,
        null,
        type,
        new Money(new BigDecimal(amount), Currency.JPY),
        LocalDate.of(2026, 10, 26),
        null,
        "test",
        PostingStatus.POSTED,
        true,
        null,
        now,
        now,
        null);
  }
}
