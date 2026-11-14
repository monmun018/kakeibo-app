package kakeibo.contexts.imports.mail.application;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import kakeibo.contexts.imports.mail.application.port.ClaimedRunSlice;
import kakeibo.contexts.imports.mail.application.port.MessageOutcome;
import kakeibo.contexts.imports.mail.application.port.Parsed;
import kakeibo.contexts.imports.mail.application.port.RecordOutcomeResult;

/** Persistence boundary for idempotent, fenced per-message run audit outcomes. */
public interface MailRunItemRepository {
    /**
     * Snapshot of a previously processed external Gmail message whose audit outcome can be reused
     * without re-fetching metadata or raw MIME payload from Gmail.
     *
     * @param externalMessageId external Gmail message identifier
     * @param messageFingerprint previously computed SHA-256 fingerprint
     * @param outcome resolved run-item outcome reflecting current candidate status
     * @param failureCode optional failure code recorded for terminal rejection outcomes
     */
    record KnownExternalMessage(
            String externalMessageId,
            String messageFingerprint,
            MessageOutcome outcome,
            String failureCode) {}

    /** Records one message outcome only while the supplied worker lease remains current. */
    RecordOutcomeResult recordOutcomeInNewTransaction(
            ClaimedRunSlice slice,
            String externalMessageId,
            String fingerprint,
            MessageOutcome outcome,
            String failureCode,
            Parsed parsedCandidate);

    /**
     * Returns the external message identifiers already durably recorded for the specified run so a
     * partial-page continuation or retry slice can skip redundant network fetches.
     */
    default Set<String> findProcessedExternalMessageIds(UUID runId, UUID userId) {
        return Set.of();
    }

    /**
     * Resolves unexpired, reusable message audit outcomes across prior runs for the specified user so
     * subsequent runs can record run-item audit entries without repeating Gmail metadata or raw
     * downloads. Messages with {@link MessageOutcome#PARSE_FAILED} are excluded so updated parsers
     * can re-evaluate them.
     */
    default Map<String, KnownExternalMessage> findReusableExternalMessages(
            UUID userId, Collection<String> externalMessageIds, OffsetDateTime now) {
        return Map.of();
    }
}
