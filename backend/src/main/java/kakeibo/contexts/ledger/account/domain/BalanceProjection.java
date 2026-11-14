package kakeibo.contexts.ledger.account.domain;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;
import kakeibo.sharedkernel.domain.Currency;

/** User/account balance projection carrying the recalculated balance and {@code updatedAt} projection timestamp. */
public record BalanceProjection(
    UUID userId, UUID accountId, Currency currency, BigDecimal balance, OffsetDateTime updatedAt) {}
