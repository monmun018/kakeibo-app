package kakeibo.contexts.imports.mail.infrastructure.external;

import java.time.OffsetDateTime;
import java.util.Locale;
import java.util.UUID;
import kakeibo.contexts.imports.mail.application.MailImportAccountCurrencyMismatchException;
import kakeibo.contexts.imports.mail.application.MailImportInvalidCandidateReviewException;
import kakeibo.contexts.imports.mail.application.port.MailTransactionCreationPort;
import kakeibo.contexts.imports.mail.application.port.MailTransactionCreationRequest;
import kakeibo.contexts.ledger.transaction.application.CanonicalTransactionApplicationService;
import kakeibo.contexts.ledger.transaction.application.CanonicalTransactionApplicationService.SourceMetadataCommand;
import kakeibo.contexts.ledger.transaction.application.CanonicalTransactionApplicationService.TransactionCreateCommand;
import kakeibo.contexts.ledger.transaction.domain.ReadTransactionType;
import kakeibo.sharedkernel.domain.Currency;
import org.springframework.stereotype.Component;

/** Maps a reviewed mail candidate to the canonical JPY Ledger creation command. */
@Component
public class LedgerMailTransactionCreationAdapter implements MailTransactionCreationPort {
  private final CanonicalTransactionApplicationService transactions;

  public LedgerMailTransactionCreationAdapter(CanonicalTransactionApplicationService transactions) {
    this.transactions = transactions;
  }

  /** Validates editable candidate values through the canonical Ledger expense rules. */
  @Override
  public void validate(MailTransactionCreationRequest request) {
    try {
      transactions.validateExpenseReview(
          request.userId(), request.accountId(), request.categoryId(), request.amount());
    } catch (IllegalArgumentException exception) {
      if (exception.getMessage() != null
          && exception.getMessage().contains("Account currency must match")) {
        throw new MailImportAccountCurrencyMismatchException(exception);
      }
      throw new MailImportInvalidCandidateReviewException(exception);
    } catch (kakeibo.sharedkernel.application.NotFoundException exception) {
      throw new MailImportInvalidCandidateReviewException(exception);
    }
  }

  /** Creates one idempotent expense transaction, retaining only the permitted source metadata. */
  @Override
  public UUID create(MailTransactionCreationRequest request) {
    OffsetDateTime now = OffsetDateTime.now();
    try {
      return transactions.create(
          new TransactionCreateCommand(
              request.userId(),
              request.accountId(),
              null,
              request.categoryId(),
              ReadTransactionType.EXPENSE,
              request.amount(),
              Currency.JPY,
              request.transactionDate(),
              request.merchant(),
              request.note(),
              request.postingStatus(),
              true,
              "mail-candidate:" + request.candidateId() + ":" + request.confirmationGeneration(),
              now,
              new SourceMetadataCommand(
                  "email",
                  "mercari",
                  null,
                  request.providerTransactionId(),
                  isPending(request.postingStatus()) ? request.providerTransactionId() : null,
                  null,
                  null,
                  request.sourceMessageFingerprint(),
                  null,
                  null,
                  now,
                  now)));
    } catch (IllegalArgumentException exception) {
      if (exception.getMessage() != null
          && exception.getMessage().contains("Account currency must match")) {
        throw new MailImportAccountCurrencyMismatchException(exception);
      }
      throw exception;
    }
  }

  private boolean isPending(String postingStatus) {
    return postingStatus != null && "pending".equals(postingStatus.toLowerCase(Locale.ROOT));
  }
}
