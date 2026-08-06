package kakeibo.contexts.accounts.application.port;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import kakeibo.contexts.transactions.domain.TransactionType;
import kakeibo.sharedkernel.domain.Currency;

public interface AccountTransactionPort {

  void recordEntry(
      UUID userId,
      UUID accountId,
      TransactionType entryType,
      BigDecimal amount,
      Currency currency,
      LocalDate txnDate,
      String note,
      String commandPrefix);

  BigDecimal currentNetEffect(UUID accountId);
}
