package kakeibo.contexts.imports.mail.application.port;

/** Port for appending mail import candidate integration events to durable storage. */
public interface MailCandidateEvents {
    /**
     * Appends a newly created candidate ready-for-review domain fact inside the owning transaction.
     *
     * @param event the versioned candidate ready fact to persist
     */
    void append(MailImportCandidateReadyV1 event);
}
