package kakeibo.platform.security;

import java.util.UUID;

/** Authenticated user identity principal extracted from a verified access token. */
public record UserPrincipal(UUID id, String email, String role, UUID familyId) {

    /** Creates a legacy principal without a bound refresh-token family identifier. */
    public UserPrincipal(UUID id, String email, String role) {
        this(id, email, role, null);
    }
}
