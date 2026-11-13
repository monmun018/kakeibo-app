package kakeibo.api.contract.transactions;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import kakeibo.api.contract.common.CurrencyDto;
import kakeibo.api.mapper.TransactionTypeMapper;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;

public class TransactionDtos {

    public record TransactionMutationRequest(
            @NotBlank @Size(max = 120) String commandKey,
            @NotNull TransactionTypeDto type,
            @NotNull UUID accountId,
            UUID toAccountId,
            UUID categoryId,
            @NotNull BigDecimal amount,
            CurrencyDto currency,
            @NotNull LocalDate txnDate,
            @Size(max = 500) String note,
            Boolean confirmSourceUnlock) {

        public TransactionMutationRequest(
                String commandKey,
                TransactionTypeDto type,
                UUID accountId,
                UUID toAccountId,
                UUID categoryId,
                BigDecimal amount,
                CurrencyDto currency,
                LocalDate txnDate,
                String note) {
            this(
                    commandKey,
                    type,
                    accountId,
                    toAccountId,
                    categoryId,
                    amount,
                    currency,
                    txnDate,
                    note,
                    null);
        }

        public TransactionType toCommandType() {
            return TransactionTypeMapper.toDomain(type);
        }
    }

    public record DeleteTransactionRequest(@NotBlank @Size(max = 120) String commandKey) {}

    public record TransactionMutationResponse(
            UUID transactionId, String commandKey, OffsetDateTime acceptedAt) {}

    public record TransactionSourceSummaryDto(
            Short providerCode, String providerKey, String mode, boolean resetAvailable) {}

    public record TransactionReadResponse(
            UUID transactionId,
            TransactionTypeDto type,
            BigDecimal amount,
            CurrencyDto currency,
            LocalDate txnDate,
            UUID accountId,
            UUID toAccountId,
            UUID categoryId,
            String counterpartyName,
            String note,
            String postingStatus,
            TransactionSourceSummaryDto source,
            String originKind,
            UUID originAccountId,
            String originAccountName,
            String originTransferDirection,
            UUID originOperationId,
            OffsetDateTime originConvertedAt) {

        public TransactionReadResponse(
                UUID transactionId,
                TransactionTypeDto type,
                BigDecimal amount,
                CurrencyDto currency,
                LocalDate txnDate,
                UUID accountId,
                UUID toAccountId,
                UUID categoryId,
                String counterpartyName,
                String note,
                String postingStatus,
                TransactionSourceSummaryDto source) {
            this(
                    transactionId,
                    type,
                    amount,
                    currency,
                    txnDate,
                    accountId,
                    toAccountId,
                    categoryId,
                    counterpartyName,
                    note,
                    postingStatus,
                    source,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null);
        }

        public TransactionReadResponse(
                UUID transactionId,
                TransactionTypeDto type,
                BigDecimal amount,
                CurrencyDto currency,
                LocalDate txnDate,
                UUID accountId,
                UUID toAccountId,
                UUID categoryId,
                String counterpartyName,
                String note,
                String postingStatus) {
            this(
                    transactionId,
                    type,
                    amount,
                    currency,
                    txnDate,
                    accountId,
                    toAccountId,
                    categoryId,
                    counterpartyName,
                    note,
                    postingStatus,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null);
        }
    }
}
