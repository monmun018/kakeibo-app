package kakeibo.contexts.imports.mail.application.port;

import java.util.UUID;

/** Inward boundary for atomically creating the Ledger transaction linked to a candidate. */
public interface MailTransactionCreationPort {
  /** Creates the transaction and returns its identifier. */
  UUID create(MailTransactionCreationRequest request);
}
