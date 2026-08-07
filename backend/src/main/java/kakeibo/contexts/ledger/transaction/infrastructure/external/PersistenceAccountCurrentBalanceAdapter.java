package kakeibo.contexts.ledger.transaction.infrastructure.external;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;
import kakeibo.contexts.ledger.account.infrastructure.persistence.AccountEntity;
import kakeibo.contexts.ledger.account.infrastructure.persistence.AccountRepository;
import kakeibo.contexts.ledger.transaction.application.port.AccountCurrentBalancePort;
import kakeibo.sharedkernel.application.NotFoundException;
import org.springframework.stereotype.Component;

@Component
public class PersistenceAccountCurrentBalanceAdapter implements AccountCurrentBalancePort {

  private final AccountRepository accountRepository;

  public PersistenceAccountCurrentBalanceAdapter(AccountRepository accountRepository) {
    this.accountRepository = accountRepository;
  }

  @Override
  public void applyDelta(UUID accountId, BigDecimal delta, OffsetDateTime updatedAt) {
    AccountEntity account =
        accountRepository
            .findById(accountId)
            .orElseThrow(() -> new NotFoundException("Account not found"));
    BigDecimal current =
        account.getCurrentBalance() != null ? account.getCurrentBalance() : BigDecimal.ZERO;
    BigDecimal next = current.add(delta);
    account.setCurrentBalance(next);
    account.setUpdatedAt(updatedAt);
    accountRepository.save(account);
  }

  @Override
  public void replaceCurrentBalance(UUID accountId, BigDecimal balance, OffsetDateTime updatedAt) {
    AccountEntity account =
        accountRepository
            .findById(accountId)
            .orElseThrow(() -> new NotFoundException("Account not found"));
    account.setCurrentBalance(balance);
    account.setUpdatedAt(updatedAt);
    accountRepository.save(account);
  }
}
