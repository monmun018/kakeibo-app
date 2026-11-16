package kakeibo.platform.security;

import java.util.UUID;

/** Domain/application signal published when one family or all user sessions are revoked. */
public record SessionRevokedEvent(UUID userId, UUID familyId) {}
