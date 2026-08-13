package kakeibo.contexts.imports.mail.application;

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
}
