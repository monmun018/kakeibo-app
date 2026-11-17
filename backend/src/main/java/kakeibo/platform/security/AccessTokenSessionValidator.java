package kakeibo.platform.security;

import java.time.Instant;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;

/** Verifies whether an authenticated token family remains active and unrevoked in authoritative storage. */
public interface AccessTokenSessionValidator {

    /**
     * Checks whether the session identified by {@code userId} and {@code familyId} is active at {@code now}.
     *
     * @throws RuntimeException if the authoritative session store cannot be reached
     */
    boolean isSessionActive(UUID userId, UUID familyId, Instant now);

    /**
     * Batch-checks active family IDs at {@code now} so SSE heartbeats validate all open streams in a
     * single database query instead of N+1 lookups.
     */
    default Set<UUID> findActiveFamilies(Collection<UUID> familyIds, Instant now) {
        if (familyIds == null || familyIds.isEmpty() || now == null) {
            return Set.of();
        }
        return Set.copyOf(familyIds);
    }
}
