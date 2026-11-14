package kakeibo.contexts.ledger.transaction.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class BalanceImpactTest {

    private static final UUID ACCOUNT_ID = UUID.fromString("00000000-0000-7000-8000-000000000003");
    private static final UUID COUNTER_ACCOUNT_ID =
            UUID.fromString("00000000-0000-7000-8000-000000000005");

    @Test
    void reversesSingleAccountImpactWithoutInventingACounterAccountDelta() {
        BalanceImpact impact = new BalanceImpact(ACCOUNT_ID, new BigDecimal("-1200"), null, null);

        assertThat(impact.reverse())
                .isEqualTo(new BalanceImpact(ACCOUNT_ID, new BigDecimal("1200"), null, null));
    }

    @Test
    void reversesBothSidesOfATransferImpact() {
        BalanceImpact impact =
                new BalanceImpact(
                        ACCOUNT_ID, new BigDecimal("-500"), COUNTER_ACCOUNT_ID, new BigDecimal("500"));

        assertThat(impact.reverse())
                .isEqualTo(
                        new BalanceImpact(
                                ACCOUNT_ID, new BigDecimal("500"), COUNTER_ACCOUNT_ID, new BigDecimal("-500")));
    }

    @Test
    void rejectsPartialCounterAccountEffects() {
        assertThatThrownBy(
                        () -> new BalanceImpact(ACCOUNT_ID, new BigDecimal("-500"), COUNTER_ACCOUNT_ID, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Counter account and delta must both be present or both be absent");

        assertThatThrownBy(
                        () -> new BalanceImpact(ACCOUNT_ID, new BigDecimal("-500"), null, BigDecimal.TEN))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Counter account and delta must both be present or both be absent");
    }

    @Test
    void rejectsMissingPrimaryEffectAndDuplicateTransferAccounts() {
        assertThatThrownBy(() -> new BalanceImpact(null, BigDecimal.ONE, null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Account impact is required");
        assertThatThrownBy(() -> new BalanceImpact(ACCOUNT_ID, null, null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Account impact is required");
        assertThatThrownBy(
                        () ->
                                new BalanceImpact(ACCOUNT_ID, BigDecimal.ONE, ACCOUNT_ID, BigDecimal.ONE.negate()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Balance impact accounts must be different");
    }
}
