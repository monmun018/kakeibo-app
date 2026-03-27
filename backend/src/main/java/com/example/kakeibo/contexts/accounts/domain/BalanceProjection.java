package com.example.kakeibo.contexts.accounts.domain;

import com.example.kakeibo.sharedkernel.domain.Currency;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record BalanceProjection(
        UUID userId,
        UUID accountId,
        Currency currency,
        BigDecimal balance,
        OffsetDateTime updatedAt) {
}
