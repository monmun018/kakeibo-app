package kakeibo.contexts.imports.mail.application;

/** Signals that the candidate lifecycle does not permit the requested review action. */
public class MailImportCandidateNotReviewableException extends RuntimeException {
    public MailImportCandidateNotReviewableException() {
        super("MAIL_IMPORT_CANDIDATE_NOT_REVIEWABLE");
    }
}
