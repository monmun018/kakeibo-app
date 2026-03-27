package com.example.kakeibo.api.contract.transactions;

import com.example.kakeibo.sharedkernel.domain.Currency;
import com.example.kakeibo.contexts.transactions.domain.ReadTransactionType;
import com.example.kakeibo.contexts.transactions.domain.TransactionType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public class LedgerTransactionDtos {

    public record RecordEntryRequest(
            @NotBlank @Size(max = 120) String commandKey,
            @NotNull UUID accountId,
            UUID categoryId,
            @NotNull TransactionType entryType,
            @NotNull BigDecimal amount,
            @NotNull Currency currency,
            @NotNull LocalDate txnDate,
            @Size(max = 500) String note) {
    }

    public record RecordTransferRequest(
            @NotBlank @Size(max = 120) String commandKey,
            @NotNull UUID fromAccountId,
            @NotNull UUID toAccountId,
            @NotNull BigDecimal amount,
            @NotNull LocalDate txnDate,
            @Size(max = 500) String note) {
    }

    public record UpdateEntryRequest(
            @NotBlank @Size(max = 120) String commandKey,
            UUID accountId,
            UUID toAccountId,
            UUID categoryId,
            TransactionType entryType,
            BigDecimal amount,
            Currency currency,
            LocalDate txnDate,
            @Size(max = 500) String note) {
    }

    public record DeleteEntryRequest(
            @NotBlank @Size(max = 120) String commandKey) {
    }

    public record CommandResponse(
            List<UUID> entryIds,
            String commandKey,
            List<UUID> ledgerEventIds,
            OffsetDateTime acceptedAt) {
    }

    public record TransactionReadResponse(
            UUID entryId,
            ReadTransactionType type,
            BigDecimal amount,
            Currency currency,
            LocalDate txnDate,
            UUID accountId,
            UUID categoryId,
            String note,
            UUID transferGroupId) {
    }
}
