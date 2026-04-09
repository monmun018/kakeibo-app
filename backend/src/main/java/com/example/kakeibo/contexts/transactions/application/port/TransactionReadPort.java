package com.example.kakeibo.contexts.transactions.application.port;

import com.example.kakeibo.sharedkernel.domain.Currency;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public interface TransactionReadPort {

    ReadPage search(
            UUID userId,
            LocalDate fromDate,
            LocalDate toDate,
            UUID accountId,
            UUID categoryId,
            String type,
            int page,
            int size);

    List<ReadTransactionRow> findForCalendar(
            UUID userId,
            LocalDate fromDate,
            LocalDate toDate,
            UUID accountId,
            UUID categoryId,
            String type);

    record ReadPage(List<ReadTransactionRow> items, int page, int size, long total) {
    }

    record ReadTransactionRow(
            UUID transactionId,
            UUID userId,
            UUID accountId,
            UUID toAccountId,
            UUID categoryId,
            String type,
            BigDecimal amount,
            Currency currency,
            LocalDate txnDate,
            String counterpartyName,
            String note,
            String postingStatus,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt) {
    }
}
