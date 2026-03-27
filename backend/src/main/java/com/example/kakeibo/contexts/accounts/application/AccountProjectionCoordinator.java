package com.example.kakeibo.contexts.accounts.application;

import com.example.kakeibo.contexts.accounts.application.port.BalanceProjectionPort;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class AccountProjectionCoordinator {

    private final BalanceProjectionPort balanceProjectionPort;

    public AccountProjectionCoordinator(BalanceProjectionPort balanceProjectionPort) {
        this.balanceProjectionPort = balanceProjectionPort;
    }

    public void rebuildAfterLedgerWrite(UUID userId, UUID accountId, LocalDate txnDate) {
        balanceProjectionPort.rebuildAfterLedgerWrite(userId, accountId, txnDate);
    }

    public void rebuildBalanceOnly(UUID userId, UUID accountId) {
        balanceProjectionPort.rebuildBalanceOnly(userId, accountId);
    }
}
