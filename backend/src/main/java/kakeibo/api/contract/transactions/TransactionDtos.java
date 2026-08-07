package kakeibo.api.contract.transactions;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import kakeibo.contexts.ledger.transaction.domain.ReadTransactionType;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;
import kakeibo.sharedkernel.domain.Currency;

public class TransactionDtos {

  public record TransactionMutationRequest(
      @NotBlank @Size(max = 120) String commandKey,
      @NotNull ReadTransactionType type,
      @NotNull UUID accountId,
      UUID toAccountId,
      UUID categoryId,
      @NotNull BigDecimal amount,
      Currency currency,
      @NotNull LocalDate txnDate,
      @Size(max = 500) String note) {

    public TransactionType toCommandType() {
      return switch (type) {
        case INCOME -> TransactionType.INCOME;
        case EXPENSE -> TransactionType.EXPENSE;
        case TRANSFER -> TransactionType.TRANSFER;
      };
    }
  }

  public record DeleteTransactionRequest(@NotBlank @Size(max = 120) String commandKey) {}

  public record TransactionMutationResponse(
      UUID transactionId, String commandKey, OffsetDateTime acceptedAt) {}

  public record TransactionReadResponse(
      UUID transactionId,
      ReadTransactionType type,
      BigDecimal amount,
      Currency currency,
      LocalDate txnDate,
      UUID accountId,
      UUID toAccountId,
      UUID categoryId,
      String counterpartyName,
      String note,
      String postingStatus) {}
}
