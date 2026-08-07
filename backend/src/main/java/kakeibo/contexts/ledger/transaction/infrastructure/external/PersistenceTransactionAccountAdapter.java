package kakeibo.contexts.ledger.transaction.infrastructure.external;

import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import kakeibo.contexts.ledger.account.infrastructure.persistence.AccountRepository;
import kakeibo.contexts.ledger.transaction.application.port.TransactionAccountPort;
import kakeibo.sharedkernel.application.NotFoundException;
import kakeibo.sharedkernel.domain.Currency;
import org.springframework.stereotype.Component;

@Component
public class PersistenceTransactionAccountAdapter implements TransactionAccountPort {

  private final AccountRepository accountRepository;

  public PersistenceTransactionAccountAdapter(AccountRepository accountRepository) {
    this.accountRepository = accountRepository;
  }

  @Override
  public AccountRef requireOwned(UUID userId, UUID accountId, String notFoundMessage) {
    return accountRepository
        .findById(accountId)
        .filter(account -> account.getUserId().equals(userId))
        .map(
            account ->
                new AccountRef(
                    account.getId(), account.getUserId(), Currency.of(account.getCurrency())))
        .orElseThrow(() -> new NotFoundException(notFoundMessage));
  }

  @Override
  public Map<UUID, String> namesByUser(UUID userId) {
    return accountRepository.findByUserId(userId).stream()
        .collect(Collectors.toMap(account -> account.getId(), account -> account.getName()));
  }
}
