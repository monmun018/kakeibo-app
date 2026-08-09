package kakeibo.contexts.imports.mail.application.port;

/** Persistence boundary for idempotent, fenced per-message run audit outcomes. */
public interface MailImportRunItemStore {
  /** Records one message outcome only while the supplied worker lease remains current. */
  RecordOutcomeResult recordOutcomeInNewTransaction(
      ClaimedRunSlice slice,
      String externalMessageId,
      String fingerprint,
      MessageOutcome outcome,
      String failureCode,
      Parsed parsedCandidate);
}
