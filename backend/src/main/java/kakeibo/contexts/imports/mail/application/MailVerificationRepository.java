package kakeibo.contexts.imports.mail.application;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

/** Persists redacted forwarding-verification evidence and one-time redirect capabilities. */
public interface MailVerificationRepository {

    /** Returns redacted verification evidence by session identity. */
    Optional<VerificationSession> findVerification(UUID sessionId);

    /**
     * Records verified Gmail evidence and advances the same current connection to ready in one short
     * transaction.
     */
    Optional<VerificationSession> recordVerificationIfCurrent(
            MailConnectionRepository.Connection expectedConnection,
            String messageId,
            OffsetDateTime messageInternalDate,
            String linkFingerprint,
            OffsetDateTime expiresAt,
            OffsetDateTime createdAt);

    /**
     * Durably records the hash of a newly issued redirect capability for an owned session.
     *
     * @return {@code true} only when the session is still usable by the owner
     */
    boolean issueRedirectNonce(
            UUID userId, UUID sessionId, String nonceHash, OffsetDateTime expiresAt, OffsetDateTime now);

    /** Atomically consumes an unexpired redirect capability and returns its redacted evidence. */
    Optional<VerificationSession> consumeRedirectNonce(
            UUID userId, String nonceHash, OffsetDateTime now);

    /** Atomically claims a legacy verification redirect before its Gmail evidence is re-fetched. */
    Optional<VerificationSession> consumeVerificationRedirect(
            UUID userId, UUID sessionId, OffsetDateTime now);

    /**
     * Marks a successfully revalidated redirect as opened in a short transaction.
     *
     * @return the locked connection only if its lifecycle still permits the transition
     */
    Optional<MailConnectionRepository.Connection> transitionConsumedRedirect(
            UUID userId, UUID sessionId, OffsetDateTime now);

    /** Redacted durable tuple identifying verified Gmail evidence without retaining content. */
    record VerificationSession(
            UUID id,
            UUID connectionId,
            String messageId,
            OffsetDateTime messageInternalDate,
            String linkFingerprint,
            OffsetDateTime expiresAt,
            OffsetDateTime consumedAt) {}
}
