package com.example.kakeibo.contexts.transactions.application.port;

import com.example.kakeibo.contexts.transactions.domain.LedgerAccountRef;
import java.util.Map;
import java.util.UUID;

public interface TransactionAccountPort {

    LedgerAccountRef requireOwned(UUID userId, UUID accountId, String notFoundMessage);

    Map<UUID, String> namesByUser(UUID userId);
}
