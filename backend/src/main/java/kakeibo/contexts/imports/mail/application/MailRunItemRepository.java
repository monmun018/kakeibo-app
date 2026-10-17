package kakeibo.contexts.imports.mail.application;

import java.util.Set;
import java.util.UUID;
import kakeibo.contexts.imports.mail.application.port.ClaimedRunSlice;
import kakeibo.contexts.imports.mail.application.port.MessageOutcome;
import kakeibo.contexts.imports.mail.application.port.Parsed;
import kakeibo.contexts.imports.mail.application.port.RecordOutcomeResult;

/** Persistence boundary for idempotent, fenced per-message run audit outcomes. */
public interface MailRunItemRepository {
  /** Records one message outcome only while the supplied worker lease remains current. */
  RecordOutcomeResult recordOutcomeInNewTransaction(
      ClaimedRunSlice slice,
      String externalMessageId,
      String fingerprint,
      MessageOutcome outcome,
      String failureCode,
      Parsed parsedCandidate);

  /**
   * Returns the external message identifiers already durably recorded for the specified run so a
   * partial-page continuation or retry slice can skip redundant network fetches.
   */
  default Set<String> findProcessedExternalMessageIds(UUID runId, UUID userId) {
    return Set.of();
  }
}
