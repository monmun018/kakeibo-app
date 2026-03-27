package com.example.kakeibo.contexts.transactions.infrastructure.external;

import com.example.kakeibo.api.error.NotFoundException;
import com.example.kakeibo.contexts.accounts.infrastructure.persistence.AccountRepository;
import com.example.kakeibo.contexts.transactions.application.port.TransactionAccountPort;
import com.example.kakeibo.contexts.transactions.domain.LedgerAccountRef;
import com.example.kakeibo.sharedkernel.domain.Currency;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

@Component
public class PersistenceTransactionAccountAdapter implements TransactionAccountPort {

    private final AccountRepository accountRepository;

    public PersistenceTransactionAccountAdapter(AccountRepository accountRepository) {
        this.accountRepository = accountRepository;
    }

    @Override
    public LedgerAccountRef requireOwned(UUID userId, UUID accountId, String notFoundMessage) {
        return accountRepository.findById(accountId)
                .filter(account -> account.getUser().getId().equals(userId))
                .map(account -> new LedgerAccountRef(account.getId(), account.getUser().getId(), Currency.of(account.getCurrency())))
                .orElseThrow(() -> new NotFoundException(notFoundMessage));
    }

    @Override
    public Map<UUID, String> namesByUser(UUID userId) {
        return accountRepository.findByUserId(userId).stream()
                .collect(Collectors.toMap(account -> account.getId(), account -> account.getName()));
    }
}
