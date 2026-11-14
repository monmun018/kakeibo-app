package kakeibo.contexts.imports.mail.application.port;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Version-1 domain fact emitted when a new mail import candidate is ready for review.
 *
 * @param eventId unique time-ordered identifier assigned to this outbox domain event
 * @param userId owner of the mail import candidate
 * @param importCandidateId unique identifier of the persisted candidate ready for review
 * @param occurredAt timestamp when the candidate was persisted
 */
public record MailImportCandidateReadyV1(
        UUID eventId, UUID userId, UUID importCandidateId, OffsetDateTime occurredAt) {

    /** Enforces non-null invariants for durable domain event serialization. */
    public MailImportCandidateReadyV1 {
        if (eventId == null) {
            throw new IllegalArgumentException("eventId is required");
        }
        if (userId == null) {
            throw new IllegalArgumentException("userId is required");
        }
        if (importCandidateId == null) {
            throw new IllegalArgumentException("importCandidateId is required");
        }
        if (occurredAt == null) {
            throw new IllegalArgumentException("occurredAt is required");
        }
    }
}
