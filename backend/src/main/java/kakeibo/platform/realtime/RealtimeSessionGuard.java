package kakeibo.platform.realtime;

import java.util.Collection;
import java.util.Set;
import java.util.UUID;

/**
 * Rechecks the validity of sessions bound to existing SSE subscriptions without coupling the
 * transport to security persistence. The opening HTTP request has already authenticated each family.
 */
@FunctionalInterface
public interface RealtimeSessionGuard {

    /**
     * Finds the set of active families in a single query for all local subscriptions.
     *
     * @param sessionIds distinct session identifiers currently held by local SSE subscribers
     * @return subset of {@code sessionIds} that remain active
     * @throws RuntimeException when session validity cannot be verified
     */
    Set<UUID> findActiveSessionIds(Collection<UUID> sessionIds);
}
