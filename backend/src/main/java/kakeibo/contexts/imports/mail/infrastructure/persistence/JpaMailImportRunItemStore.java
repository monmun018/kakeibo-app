package kakeibo.contexts.imports.mail.infrastructure.persistence;

import com.github.f4b6a3.uuid.UuidCreator;
import java.time.OffsetDateTime;
import java.util.Optional;
import kakeibo.contexts.imports.mail.application.port.ClaimedRunSlice;
import kakeibo.contexts.imports.mail.application.port.MailImportRunItemStore;
import kakeibo.contexts.imports.mail.application.port.MessageOutcome;
import kakeibo.contexts.imports.mail.application.port.Parsed;
import kakeibo.contexts.imports.mail.domain.candidate.CandidateStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Creates at most one outcome per fenced run message and provider event. */
@Component
@RequiredArgsConstructor
public class JpaMailImportRunItemStore implements MailImportRunItemStore {
  private final MailImportRunRepository runs;
  private final MailImportRunItemRepository items;
  private final MailImportMessageRepository messages;
  private final MailImportCandidateRepository candidates;

  @Override
  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public boolean recordOutcomeInNewTransaction(
      ClaimedRunSlice slice,
      String externalMessageId,
      String fingerprint,
      MessageOutcome outcome,
      String failureCode,
      Parsed parsedCandidate) {
    Optional<MailImportRunEntity> run = runs.findForFence(slice.runId());
    if (run.isEmpty()
        || !slice.leaseOwner().equals(run.get().getLeaseOwner())
        || slice.leaseGeneration() != run.get().getLeaseGeneration()
        || run.get().getLeaseUntil() == null
        || !run.get().getLeaseUntil().isAfter(OffsetDateTime.now())
        || items.existsByRunIdAndMessageFingerprint(slice.runId(), fingerprint)) return false;
    OffsetDateTime now = OffsetDateTime.now();
    MailImportRunItemEntity item = new MailImportRunItemEntity();
    item.setId(UuidCreator.getTimeOrderedEpoch());
    item.setRunId(slice.runId());
    item.setMessageFingerprint(fingerprint);
    item.setOutcome(outcome.name());
    item.setCreatedAt(now);
    try {
      items.saveAndFlush(item);
    } catch (DataIntegrityViolationException duplicate) {
      return false;
    }
    MailImportMessageEntity message = new MailImportMessageEntity();
    message.setId(UuidCreator.getTimeOrderedEpoch());
    message.setUserId(slice.userId());
    message.setExternalMessageId(externalMessageId);
    message.setMessageFingerprint(fingerprint);
    message.setInternalDate(now);
    message.setNormalizedRecipientsJson("[]");
    message.setAuthenticationEvidenceJson("{}");
    message.setOutcome(outcome.name());
    message.setFailureCode(failureCode);
    message.setAuditExpiresAt(now.plusDays(90));
    message.setCreatedAt(now);
    MailImportMessageEntity persistedMessage =
        messages
            .findByUserIdAndMessageFingerprint(slice.userId(), fingerprint)
            .orElseGet(() -> messages.save(message));
    if (parsedCandidate != null)
      saveCandidate(slice, persistedMessage, fingerprint, parsedCandidate, now);
    return true;
  }

  private void saveCandidate(
      ClaimedRunSlice slice,
      MailImportMessageEntity message,
      String fingerprint,
      Parsed parsed,
      OffsetDateTime now) {
    MailImportCandidateEntity candidate = new MailImportCandidateEntity();
    candidate.setId(UuidCreator.getTimeOrderedEpoch());
    candidate.setUserId(slice.userId());
    candidate.setSourceMessageId(message.getId());
    candidate.setSourceMessageFingerprint(fingerprint);
    candidate.setProvider(parsed.provider());
    candidate.setProviderMessageType(parsed.providerMessageType());
    candidate.setProviderTransactionId(parsed.providerTransactionId());
    candidate.setAmount(parsed.amount());
    candidate.setCurrency(parsed.currency().getCurrencyCode());
    candidate.setOccurredAt(parsed.occurredAt());
    candidate.setTransactionDate(parsed.transactionDate());
    candidate.setMerchant(parsed.merchant());
    candidate.setPaymentMethod(parsed.paymentMethod());
    candidate.setFundingBreakdownJson("{}");
    candidate.setPostingStatus(parsed.postingStatus());
    candidate.setStatus(CandidateStatus.PENDING_REVIEW.name());
    candidate.setConfirmationGeneration(1);
    candidate.setCreatedAt(now);
    candidate.setUpdatedAt(now);
    try {
      candidates.saveAndFlush(candidate);
    } catch (DataIntegrityViolationException ignored) {
    }
  }
}
