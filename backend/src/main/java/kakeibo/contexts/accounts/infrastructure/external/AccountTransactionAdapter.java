package kakeibo.contexts.accounts.infrastructure.external;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import kakeibo.contexts.accounts.application.port.AccountTransactionPort;
import kakeibo.contexts.transactions.application.RecordEntryCommand;
import kakeibo.contexts.transactions.application.TransactionApplicationService;
import kakeibo.contexts.transactions.domain.TransactionType;
import kakeibo.contexts.transactions.infrastructure.persistence.TransactionRepository;
import kakeibo.sharedkernel.domain.Currency;
import org.springframework.stereotype.Component;

@Component
public class AccountTransactionAdapter implements AccountTransactionPort {

  private final TransactionApplicationService transactionApplicationService;
  private final TransactionRepository transactionRepository;

  public AccountTransactionAdapter(
      TransactionApplicationService transactionApplicationService,
      TransactionRepository transactionRepository) {
    this.transactionApplicationService = transactionApplicationService;
    this.transactionRepository = transactionRepository;
  }

  @Override
  public void recordEntry(
      UUID userId,
      UUID accountId,
      TransactionType entryType,
      BigDecimal amount,
      Currency currency,
      LocalDate txnDate,
      String note,
      String commandPrefix) {
    transactionApplicationService.recordEntry(
        new RecordEntryCommand(
            userId,
            "sys-" + commandPrefix + "-" + UUID.randomUUID(),
            accountId,
            null,
            entryType,
            amount,
            currency,
            txnDate,
            note));
  }

  @Override
  public BigDecimal currentNetEffect(UUID accountId) {
    BigDecimal effect = transactionRepository.sumNetEffectByAccountId(accountId);
    return effect != null ? effect : BigDecimal.ZERO;
  }
}
