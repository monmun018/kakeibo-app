package kakeibo.platform.security;

import java.time.Clock;
import java.util.Collection;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import kakeibo.platform.realtime.RealtimeSessionGuard;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * Bridges {@link RealtimeSessionGuard} in the SSE transport layer to the authoritative {@link
 * AccessTokenSessionValidator}, isolating realtime transport from security domain types.
 */
@Component
public class SecurityRealtimeSessionGuard implements RealtimeSessionGuard {

    private final ObjectProvider<AccessTokenSessionValidator> sessionValidatorProvider;
    private final Clock clock;

    /**
     * Creates a realtime session guard backed by the active {@link AccessTokenSessionValidator}.
     *
     * @param sessionValidatorProvider deferred provider for authoritative session verification
     * @param clock UTC clock used to evaluate expiry deadlines
     */
    public SecurityRealtimeSessionGuard(
            ObjectProvider<AccessTokenSessionValidator> sessionValidatorProvider, Clock clock) {
        this.sessionValidatorProvider =
                Objects.requireNonNull(
                        sessionValidatorProvider, "sessionValidatorProvider must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    /** {@inheritDoc} */
    @Override
    public Set<UUID> findActiveSessionIds(Collection<UUID> sessionIds) {
        if (sessionIds == null || sessionIds.isEmpty()) {
            return Set.of();
        }
        AccessTokenSessionValidator validator = sessionValidatorProvider.getIfAvailable();
        if (validator == null) {
            throw new IllegalStateException("Session validator unavailable");
        }
        return validator.findActiveFamilies(sessionIds, clock.instant());
    }
}
