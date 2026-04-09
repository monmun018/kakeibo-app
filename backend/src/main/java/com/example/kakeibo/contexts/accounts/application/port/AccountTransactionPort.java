package com.example.kakeibo.contexts.accounts.application.port;

import com.example.kakeibo.contexts.transactions.domain.TransactionType;
import com.example.kakeibo.sharedkernel.domain.Currency;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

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
