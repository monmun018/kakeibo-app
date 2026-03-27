package com.example.kakeibo.contexts.accounts.application.port;

import java.time.LocalDate;
import java.util.UUID;

public interface BalanceProjectionPort {

    void rebuildAfterLedgerWrite(UUID userId, UUID accountId, LocalDate txnDate);

    void rebuildBalanceOnly(UUID userId, UUID accountId);
}
