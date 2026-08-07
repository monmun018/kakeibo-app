package kakeibo.contexts.ledger.account.domain;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;
import kakeibo.sharedkernel.domain.Currency;

public record BalanceProjection(
    UUID userId, UUID accountId, Currency currency, BigDecimal balance, OffsetDateTime updatedAt) {}
