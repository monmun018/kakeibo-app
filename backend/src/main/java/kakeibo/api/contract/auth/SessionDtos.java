package kakeibo.api.contract.auth;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Request and response DTO contracts for user session inspection and revocation endpoints. */
public class SessionDtos {

    /** Active device session summary returned to its authenticated owner. */
    public record UserSessionResponse(
            UUID deviceId,
            boolean current,
            boolean trusted,
            String browserLabel,
            Instant createdAt,
            Instant lastActiveAt,
            Instant idleExpiresAt,
            Instant absoluteExpiresAt) {}

    /** List wrapper of active sessions belonging to the authenticated user. */
    public record SessionListResponse(List<UserSessionResponse> sessions) {}

    /** Outcome returned when revoking a single device session. */
    public record RevokeSessionResponse(UUID deviceId, boolean revokedCurrentSession) {}

    /** Outcome returned when revoking every active session belonging to the user. */
    public record RevokeAllSessionsResponse(int revokedCount) {}
}
