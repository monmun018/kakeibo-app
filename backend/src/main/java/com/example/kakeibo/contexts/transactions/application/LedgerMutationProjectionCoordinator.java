package com.example.kakeibo.contexts.transactions.application;

import java.time.LocalDate;
import java.util.Collection;
import java.util.UUID;

public interface LedgerMutationProjectionCoordinator {

    void rebuildAfterMutation(UUID userId, Collection<UUID> accountIds, Collection<LocalDate> txnDates);
}
