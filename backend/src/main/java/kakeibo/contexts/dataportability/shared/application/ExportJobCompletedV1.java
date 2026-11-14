package kakeibo.contexts.dataportability.shared.application;

import java.time.OffsetDateTime;
import java.util.UUID;
import kakeibo.contexts.dataportability.shared.domain.ExportType;

/**
 * Version-1 domain fact emitted when an export job finishes generating its file successfully.
 *
 * @param eventId unique time-ordered identifier assigned to this outbox domain event
 * @param userId owner of the completed export job
 * @param exportJobId unique identifier of the export job
 * @param exportType functional type of the export job (e.g. TRANSACTIONS, BACKUP)
 * @param occurredAt timestamp when the export job was marked completed
 */
public record ExportJobCompletedV1(
        UUID eventId, UUID userId, UUID exportJobId, ExportType exportType, OffsetDateTime occurredAt) {

    /** Enforces non-null invariants for durable domain event serialization. */
    public ExportJobCompletedV1 {
        if (eventId == null) {
            throw new IllegalArgumentException("eventId is required");
        }
        if (userId == null) {
            throw new IllegalArgumentException("userId is required");
        }
        if (exportJobId == null) {
            throw new IllegalArgumentException("exportJobId is required");
        }
        if (exportType == null) {
            throw new IllegalArgumentException("exportType is required");
        }
        if (occurredAt == null) {
            throw new IllegalArgumentException("occurredAt is required");
        }
    }
}
