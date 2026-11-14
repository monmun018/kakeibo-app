package kakeibo.contexts.imports.mail.application;

/** Signals that an action used a stale candidate version and must be refreshed before retrying. */
public class MailImportCandidateVersionConflictException extends RuntimeException {
    public MailImportCandidateVersionConflictException() {
        super("MAIL_IMPORT_CANDIDATE_VERSION_CONFLICT");
    }
}
