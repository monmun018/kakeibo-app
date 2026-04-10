package com.example.kakeibo.contexts.transactions.application.port;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public interface AccountCurrentBalancePort {

    void applyDelta(UUID accountId, BigDecimal delta, OffsetDateTime updatedAt);

    void replaceCurrentBalance(UUID accountId, BigDecimal balance, OffsetDateTime updatedAt);
}
