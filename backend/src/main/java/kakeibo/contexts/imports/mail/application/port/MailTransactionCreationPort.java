package kakeibo.contexts.imports.mail.application.port;

import java.util.UUID;

/** Inward boundary for atomically creating the Ledger transaction linked to a candidate. */
public interface MailTransactionCreationPort {
  /**
   * Validates JPY expense values against canonical Ledger ownership and category rules without
   * writing state, so review edits cannot persist invalid values.
   */
  void validate(MailTransactionCreationRequest request);

  /** Creates the transaction and returns its identifier. */
  UUID create(MailTransactionCreationRequest request);
}
