package kakeibo.contexts.ledger.transaction.domain;

import java.math.BigDecimal;
import java.util.UUID;

/** Describes the deterministic account balance deltas caused by one Ledger transaction. */
public record BalanceImpact(
        UUID accountId, BigDecimal accountDelta, UUID counterAccountId, BigDecimal counterDelta) {

    /** Ensures a primary effect and an all-or-nothing counter-account effect. */
    public BalanceImpact {
        if (accountId == null || accountDelta == null) {
            throw new IllegalArgumentException("Account impact is required");
        }
        if ((counterAccountId == null) != (counterDelta == null)) {
            throw new IllegalArgumentException(
                    "Counter account and delta must both be present or both be absent");
        }
        if (accountId.equals(counterAccountId)) {
            throw new IllegalArgumentException("Balance impact accounts must be different");
        }
    }

    /** Returns the equal and opposite deltas used to undo this transaction's balance effect. */
    public BalanceImpact reverse() {
        return new BalanceImpact(
                accountId,
                accountDelta.negate(),
                counterAccountId,
                counterDelta == null ? null : counterDelta.negate());
    }
}
