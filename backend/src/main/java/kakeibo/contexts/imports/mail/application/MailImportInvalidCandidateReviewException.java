package kakeibo.contexts.imports.mail.application;

/** Signals that a candidate review value violates canonical Ledger expense invariants. */
public class MailImportInvalidCandidateReviewException extends RuntimeException {
    public MailImportInvalidCandidateReviewException(Throwable cause) {
        super("MAIL_IMPORT_INVALID_CANDIDATE_REVIEW", cause);
    }
}
